package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort.ResultadoCargo;
import cl.bancoaustral.tav.msoperaciones.application.port.out.LiberacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.LiberacionRepositoryPort.ConflictoDeVersionException;
import cl.bancoaustral.tav.msoperaciones.domain.CodigoRechazoLiberacion;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.Liberacion;
import cl.bancoaustral.tav.msoperaciones.domain.MotivoRechazoCore;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.RechazoLiberacion;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Liberación en lote (HU-05, RN-14 y RN-16 a RN-19). Cada operación se procesa por separado: un rechazo o una falla
 * no afecta a las demás. Por cada una:
 * <ol>
 *   <li>si se agotó el presupuesto del lote, SERVICIO_NO_DISPONIBLE sin tocar la base ni el core (decisión 1);</li>
 *   <li>se lee solo si es de la empresa activa (si no, OPERACION_NO_ENCONTRADA);</li>
 *   <li>validaciones locales: estado, fecha vencida y corte de las 16:00. No dejan evento (decisión 7);</li>
 *   <li>fecha futura: LIBERADA con cargo PENDIENTE, sin llamar al core (RN-17);</li>
 *   <li>fecha de hoy: EN_PROCESO con control de versión (así dos liberaciones concurrentes no cargan dos veces),
 *       cargo en el core y resultado: APLICADO, RECHAZADO por saldo o bloqueo, o reversa ante un resultado incierto
 *       (RN-19, sin reintento).</li>
 * </ol>
 * El presupuesto se mide con su propia fuente de tiempo, no con el reloj de negocio (spec HU-05, paso 1).
 */
public class LiberarLoteUseCase {

    public static final int MAXIMO_LOTE = 10;
    /** El BFF espera 20 s la liberación; el peor caso es el presupuesto más una operación en curso (spec T1). */
    public static final Duration PRESUPUESTO_POR_DEFECTO = Duration.ofSeconds(8);

    private static final Logger LOG = LoggerFactory.getLogger(LiberarLoteUseCase.class);

    private final LiberacionRepositoryPort repositorio;
    private final CargoPort core;
    private final Clock reloj;
    private final InstantSource tiempo;
    private final Duration presupuesto;

    public LiberarLoteUseCase(LiberacionRepositoryPort repositorio, CargoPort core, Clock reloj,
            InstantSource tiempo, Duration presupuesto) {
        this.repositorio = repositorio;
        this.core = core;
        this.reloj = reloj;
        this.tiempo = tiempo;
        this.presupuesto = presupuesto;
    }

    public void autorizar(SolicitanteLiberacion solicitante) {
        if (!solicitante.puedeLiberar()) {
            throw new SinFuncionalidadException(SolicitanteLiberacion.FUNCIONALIDAD);
        }
    }

    public ResultadoLoteLiberacion ejecutar(SolicitanteLiberacion solicitante, List<UUID> operacionIds) {
        autorizar(solicitante);
        validarLote(operacionIds);
        var lote = new EstadoLote(tiempo.instant());
        List<ResultadoLiberacionOperacion> resultados = new ArrayList<>();
        for (UUID id : operacionIds) {
            lote.leida = null;
            try {
                resultados.add(liberarUna(solicitante, id, lote));
            } catch (RuntimeException e) {
                // RN-14: la falla afecta solo a esta operación
                LOG.error("Falla de infraestructura al liberar la operación {}", id, e);
                resultados.add(servicioNoDisponible(id, lote.leida));
            }
        }
        return ResultadoLoteLiberacion.de(resultados);
    }

    static void validarLote(List<UUID> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > MAXIMO_LOTE) {
            throw new LoteInvalidoException("El lote debe tener entre 1 y " + MAXIMO_LOTE + " operaciones");
        }
        if (ids.stream().anyMatch(Objects::isNull) || new HashSet<>(ids).size() != ids.size()) {
            throw new LoteInvalidoException("El lote tiene operaciones repetidas o vacías");
        }
    }

    private static final class EstadoLote {
        final Instant inicio;
        /** La petición al core no salió en este lote: no se le vuelve a llamar (cortocircuito). */
        boolean coreCaido;
        /** La última versión conocida de la operación en curso, para informar una falla. */
        Operacion leida;

        EstadoLote(Instant inicio) {
            this.inicio = inicio;
        }
    }

    private boolean presupuestoAgotado(EstadoLote lote) {
        return Duration.between(lote.inicio, tiempo.instant()).compareTo(presupuesto) > 0;
    }

    private ResultadoLiberacionOperacion liberarUna(SolicitanteLiberacion solicitante, UUID id, EstadoLote lote) {
        for (int intento = 0; intento < 2; intento++) {
            if (presupuestoAgotado(lote)) {
                return servicioNoDisponible(id, lote.leida);
            }
            Optional<Operacion> leida = repositorio.buscar(id, solicitante.empresaId());
            if (leida.isEmpty()) {
                return ResultadoLiberacionOperacion.sinOperacion(id, CodigoRechazoLiberacion.OPERACION_NO_ENCONTRADA);
            }
            Operacion operacion = leida.get();
            lote.leida = operacion;
            Instant ahora = reloj.instant();

            Optional<RechazoLiberacion> local = operacion.rechazoDeLiberacion(ahora);
            if (local.isPresent()) {
                return ResultadoLiberacionOperacion.rechazada(operacion, local.get());
            }

            if (!operacion.requiereCargoInmediato(ahora)) {
                Liberacion pendiente = operacion.liberarConCargoPendiente(solicitante.usuarioId(), ahora);
                try {
                    repositorio.guardar(pendiente, operacion.version());
                } catch (ConflictoDeVersionException e) {
                    continue; // otra transacción la cambió: se relee y se valida de nuevo
                }
                return ResultadoLiberacionOperacion.liberada(pendiente.operacion());
            }

            if (lote.coreCaido) {
                return rechazo(operacion, CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
            }
            Liberacion enProceso = operacion.iniciarCargo(solicitante.usuarioId(), ahora);
            try {
                repositorio.guardar(enProceso, operacion.version());
            } catch (ConflictoDeVersionException e) {
                continue; // otra liberación concurrente: al releer ya no está en SIN_CARGO
            }
            lote.leida = enProceso.operacion();
            return cargar(enProceso.operacion(), lote);
        }
        // Dos conflictos seguidos: se informa sin insistir
        return repositorio.buscar(id, solicitante.empresaId())
                .map(o -> rechazo(o, CodigoRechazoLiberacion.ESTADO_INVALIDO))
                .orElseGet(() -> ResultadoLiberacionOperacion.sinOperacion(id,
                        CodigoRechazoLiberacion.OPERACION_NO_ENCONTRADA));
    }

    /** La operación ya está confirmada en EN_PROCESO: se llama al core una sola vez (RN-19, sin reintento). */
    private ResultadoLiberacionOperacion cargar(Operacion enProceso, EstadoLote lote) {
        ResultadoCargo resultado;
        try {
            resultado = core.cargar(enProceso.id(), enProceso.datos().cuentaCargo(),
                    enProceso.datos().monto().valor());
        } catch (RuntimeException e) {
            LOG.warn("Resultado del cargo de la operación {} desconocido: {}", enProceso.id(),
                    e.getClass().getSimpleName());
            resultado = ResultadoCargo.INCIERTO;
        }
        Instant ahora = reloj.instant();
        return switch (resultado) {
            case OK -> finalizar(enProceso, enProceso.aplicarCargo(ahora));
            case SALDO_INSUFICIENTE -> finalizar(enProceso,
                    enProceso.rechazarPorCore(MotivoRechazoCore.SALDO_INSUFICIENTE, EstadoCargo.RECHAZADO, ahora));
            case CUENTA_BLOQUEADA -> finalizar(enProceso,
                    enProceso.rechazarPorCore(MotivoRechazoCore.CUENTA_BLOQUEADA, EstadoCargo.RECHAZADO, ahora));
            case YA_REVERSADO -> finalizar(enProceso,
                    enProceso.rechazarPorCore(MotivoRechazoCore.TIMEOUT_CORE, EstadoCargo.REVERSADO, ahora));
            case INCIERTO -> finalizar(enProceso,
                    enProceso.rechazarPorCore(MotivoRechazoCore.TIMEOUT_CORE, reversar(enProceso), reloj.instant()));
            case NO_ENVIADO -> {
                lote.coreCaido = true;
                yield volverASinCargo(enProceso);
            }
            case CUENTA_NO_ENCONTRADA -> {
                LOG.error("El core no encontró la cuenta cargo de la operación {}", enProceso.id());
                yield volverASinCargo(enProceso);
            }
            case INCONSISTENTE -> {
                // Sin reversa: podría anular un cargo legítimo. Queda EN_PROCESO para la conciliación (S3)
                LOG.error("El core informa un cargo inconsistente para la operación {}", enProceso.id());
                yield rechazo(enProceso, CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
            }
        };
    }

    /** Decisiones 5 y 6: con la reversa confirmada (REVERSADA o NO_APLICA), REVERSADO; si falla, EN_PROCESO. */
    private EstadoCargo reversar(Operacion enProceso) {
        try {
            core.reversar(enProceso.id());
            return EstadoCargo.REVERSADO;
        } catch (RuntimeException e) {
            LOG.error("No se confirmó la reversa de la operación {}: el cargo queda indeterminado", enProceso.id(),
                    e);
            return EstadoCargo.EN_PROCESO;
        }
    }

    /** Guarda el resultado del cargo. Si la base falla, la operación queda EN_PROCESO (S3). */
    private ResultadoLiberacionOperacion finalizar(Operacion enProceso, Liberacion resultado) {
        try {
            repositorio.guardar(resultado, enProceso.version());
        } catch (RuntimeException e) {
            LOG.error("No se pudo guardar el resultado del cargo de la operación {}: queda EN_PROCESO",
                    enProceso.id(), e);
            return rechazo(enProceso, CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
        }
        Operacion operacion = resultado.operacion();
        if (operacion.motivoRechazo() != null) {
            return ResultadoLiberacionOperacion.rechazada(operacion,
                    RechazoLiberacion.de(CodigoRechazoLiberacion.de(operacion.motivoRechazo())));
        }
        return ResultadoLiberacionOperacion.liberada(operacion);
    }

    /** No hubo cargo: vuelve a FIRMADA / SIN_CARGO para poder liberarla después. */
    private ResultadoLiberacionOperacion volverASinCargo(Operacion enProceso) {
        Liberacion vuelta = enProceso.volverASinCargo(reloj.instant());
        try {
            repositorio.guardar(vuelta, enProceso.version());
        } catch (RuntimeException e) {
            LOG.error("No se pudo devolver la operación {} a SIN_CARGO: queda EN_PROCESO", enProceso.id(), e);
            return rechazo(enProceso, CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
        }
        return rechazo(vuelta.operacion(), CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
    }

    private static ResultadoLiberacionOperacion rechazo(Operacion operacion, CodigoRechazoLiberacion codigo) {
        return ResultadoLiberacionOperacion.rechazada(operacion, RechazoLiberacion.de(codigo));
    }

    private static ResultadoLiberacionOperacion servicioNoDisponible(UUID id, Operacion conocida) {
        return conocida == null
                ? ResultadoLiberacionOperacion.sinOperacion(id, CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE)
                : rechazo(conocida, CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
    }
}
