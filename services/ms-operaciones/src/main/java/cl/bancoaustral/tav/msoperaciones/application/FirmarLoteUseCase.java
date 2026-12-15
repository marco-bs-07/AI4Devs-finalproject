package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.ResultadoFirmaOperacion.Resultado;
import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort.ConflictoDeVersionException;
import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort.FirmaDuplicadaException;
import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort.OperacionConFirmas;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.domain.CodigoRechazoFirma;
import cl.bancoaustral.tav.msoperaciones.domain.EvaluacionPoderes;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.RechazoFirma;
import cl.bancoaustral.tav.msoperaciones.domain.ResultadoEvaluacion;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Firma en lote (HU-04, RN-07 a RN-14). Cada operación se procesa por separado: un rechazo o una falla no afecta a
 * las demás. Por cada una:
 * <ol>
 *   <li>se lee con sus firmas, solo si es de la empresa activa (si no, OPERACION_NO_ENCONTRADA);</li>
 *   <li>validaciones locales (estado, duplicada, fecha vencida, corte), sin llamar al simulador;</li>
 *   <li>sim-firmas-poderes evalúa la firma con los firmantes previos;</li>
 *   <li>se guarda con control de versión. Si otra firma ganó la carrera, se reintenta una vez releyendo, así que
 *       se evalúa con el firmante nuevo.</li>
 * </ol>
 * Todo rechazo de una operación existente queda en el historial como FIRMA_RECHAZADA (decisión 4). Si el simulador
 * no responde, las operaciones siguientes ya no lo llaman (un lote de 10 no suma 10 timeouts).
 * <p>Presupuesto del lote: antes de cada operación (y de cada reintento) se revisa el tiempo transcurrido. Si se
 * agotó (simulador lento que sí responde, base o pool lentos), la operación se rechaza con SERVICIO_NO_DISPONIBLE
 * sin tocar la base ni el simulador, para responder antes de que el BFF corte la petición.
 * <p>Cualquier otra falla de infraestructura solo afecta a la operación en la que ocurre (RN-14). Si falla el
 * registro del rechazo en el historial, se responde igual con el código de negocio.
 */
public class FirmarLoteUseCase {

    public static final String FUNCIONALIDAD = "FIRMAR";
    public static final int MAXIMO_LOTE = 10;
    /** Por debajo del timeout del BFF hacia ms-operaciones (10 s). */
    public static final Duration PRESUPUESTO_POR_DEFECTO = Duration.ofSeconds(2);

    private static final Logger LOG = LoggerFactory.getLogger(FirmarLoteUseCase.class);

    private final FirmaRepositoryPort repositorio;
    private final PoderesPort poderes;
    private final Clock reloj;
    private final Duration presupuesto;

    public FirmarLoteUseCase(FirmaRepositoryPort repositorio, PoderesPort poderes, Clock reloj) {
        this(repositorio, poderes, reloj, PRESUPUESTO_POR_DEFECTO);
    }

    /**
     * @param presupuesto tiempo máximo del lote para seguir llamando al simulador. Debe ser menor que el timeout del
     *     BFF hacia ms-operaciones, para que el usuario reciba el resultado de lo que sí se firmó.
     */
    public FirmarLoteUseCase(FirmaRepositoryPort repositorio, PoderesPort poderes, Clock reloj, Duration presupuesto) {
        this.repositorio = repositorio;
        this.poderes = poderes;
        this.reloj = reloj;
        this.presupuesto = presupuesto;
    }

    public void autorizar(SolicitanteFirma solicitante) {
        if (!solicitante.puedeFirmar()) {
            throw new SinFuncionalidadException(FUNCIONALIDAD);
        }
    }

    public ResultadoLoteFirma ejecutar(SolicitanteFirma solicitante, List<UUID> operacionIds) {
        autorizar(solicitante);
        validarLote(operacionIds);
        var lote = new EstadoLote(reloj.instant());
        List<ResultadoFirmaOperacion> resultados = new ArrayList<>();
        for (UUID id : operacionIds) {
            lote.leida = null;
            lote.guardando = false;
            try {
                resultados.add(firmarUna(solicitante, id, lote));
            } catch (RuntimeException e) {
                resultados.add(fallaDeInfraestructura(solicitante, id, lote, e));
            }
        }
        return ResultadoLoteFirma.de(resultados);
    }

    static void validarLote(List<UUID> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > MAXIMO_LOTE) {
            throw new LoteInvalidoException("El lote debe tener entre 1 y " + MAXIMO_LOTE + " operaciones");
        }
        // stream y no contains(null): las listas inmutables lanzan NPE con contains(null)
        if (ids.stream().anyMatch(java.util.Objects::isNull) || new HashSet<>(ids).size() != ids.size()) {
            throw new LoteInvalidoException("El lote tiene operaciones repetidas o vacías");
        }
    }

    private static final class EstadoLote {
        final Instant inicio;
        /** El simulador ya falló en este lote: no se le vuelve a llamar. */
        boolean simuladorCaido;
        /** La última lectura de la operación en curso, para informar una falla de infraestructura. */
        Operacion leida;
        /** La falla ocurrió al guardar la firma: el resultado es incierto y no se registra FIRMA_RECHAZADA. */
        boolean guardando;

        EstadoLote(Instant inicio) {
            this.inicio = inicio;
        }
    }

    private boolean presupuestoAgotado(EstadoLote lote) {
        return Duration.between(lote.inicio, reloj.instant()).compareTo(presupuesto) > 0;
    }

    /**
     * RN-14: la falla afecta solo a esta operación. Si ocurrió al guardar la firma, el commit pudo haberse aplicado:
     * no se registra FIRMA_RECHAZADA y se informa el estado releído, si se puede leer.
     */
    private ResultadoFirmaOperacion fallaDeInfraestructura(SolicitanteFirma solicitante, UUID id, EstadoLote lote,
            RuntimeException causa) {
        LOG.error("Falla de infraestructura al firmar la operación {}", id, causa);
        var rechazo = RechazoFirma.de(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
        Operacion leida = lote.leida;
        if (leida == null) {
            return sinOperacion(id, rechazo);
        }
        if (lote.guardando) {
            try {
                leida = repositorio.buscar(id, solicitante.empresaId()).map(OperacionConFirmas::operacion)
                        .orElse(leida);
            } catch (RuntimeException e) {
                LOG.warn("No se pudo releer la operación {} tras la falla al guardar", id, e);
            }
            return new ResultadoFirmaOperacion(id, leida.numero(), Resultado.RECHAZADA, leida.estado(), null,
                    rechazo.codigo(), rechazo.mensaje());
        }
        return rechazar(leida, solicitante, rechazo);
    }

    private static ResultadoFirmaOperacion sinOperacion(UUID id, RechazoFirma rechazo) {
        return new ResultadoFirmaOperacion(id, null, Resultado.RECHAZADA, null, null, rechazo.codigo(),
                rechazo.mensaje());
    }

    private ResultadoFirmaOperacion firmarUna(SolicitanteFirma solicitante, UUID id, EstadoLote lote) {
        for (int intento = 0; intento < 2; intento++) {
            if (presupuestoAgotado(lote)) {
                // Sin tocar la base: informa lo último leído (en un reintento) o solo el id
                var rechazo = RechazoFirma.de(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
                Operacion previa = lote.leida;
                return previa == null ? sinOperacion(id, rechazo)
                        : new ResultadoFirmaOperacion(id, previa.numero(), Resultado.RECHAZADA, previa.estado(), null,
                                rechazo.codigo(), rechazo.mensaje());
            }
            Optional<OperacionConFirmas> leida = repositorio.buscar(id, solicitante.empresaId());
            if (leida.isEmpty()) {
                var rechazo = RechazoFirma.de(CodigoRechazoFirma.OPERACION_NO_ENCONTRADA);
                return new ResultadoFirmaOperacion(id, null, Resultado.RECHAZADA, null, null, rechazo.codigo(),
                        rechazo.mensaje());
            }
            Operacion operacion = leida.get().operacion();
            lote.leida = operacion;
            List<Firma> firmas = leida.get().firmas();

            Optional<RechazoFirma> local = operacion.rechazoDeFirma(solicitante.usuarioId(), firmas, reloj.instant());
            if (local.isPresent()) {
                return rechazar(operacion, solicitante, local.get());
            }
            if (lote.simuladorCaido) {
                return rechazar(operacion, solicitante, RechazoFirma.de(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE));
            }

            EvaluacionPoderes evaluacion;
            try {
                evaluacion = poderes.evaluarFirma(operacion.datos().cuentaCargo(), operacion.datos().monto().valor(),
                        solicitante.rut(), firmas.stream().map(Firma::rutFirmante).toList());
            } catch (ServicioNoDisponibleException e) {
                lote.simuladorCaido = true;
                return rechazar(operacion, solicitante, RechazoFirma.de(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE));
            }
            if (!evaluacion.resultado().aceptada()) {
                var codigo = evaluacion.resultado() == ResultadoEvaluacion.SIN_PODERES
                        ? CodigoRechazoFirma.SIN_PODERES : CodigoRechazoFirma.MONTO_EXCEDIDO;
                return rechazar(operacion, solicitante, RechazoFirma.de(codigo));
            }

            var aceptada = operacion.firmar(solicitante.firmante(), evaluacion, reloj.instant());
            try {
                lote.guardando = true;
                repositorio.guardarFirma(aceptada, operacion.version());
            } catch (ConflictoDeVersionException e) {
                lote.guardando = false;
                continue; // otra firma la cambió: se relee y se vuelve a evaluar con los firmantes nuevos
            } catch (FirmaDuplicadaException e) {
                lote.guardando = false;
                // Otra petición del mismo usuario ganó la carrera: se informa el estado actual, no el leído
                return rechazar(releer(id, solicitante, operacion), solicitante,
                        RechazoFirma.de(CodigoRechazoFirma.FIRMA_DUPLICADA));
            }
            lote.guardando = false;
            Operacion firmada = aceptada.operacion();
            boolean completa = evaluacion.resultado() == ResultadoEvaluacion.FIRMA_COMPLETA;
            return new ResultadoFirmaOperacion(id, firmada.numero(),
                    completa ? Resultado.FIRMA_COMPLETA : Resultado.FIRMA_PARCIAL, firmada.estado(),
                    evaluacion.grupo(), null, null);
        }
        // Dos conflictos seguidos: se informa sin insistir
        return repositorio.buscar(id, solicitante.empresaId())
                .map(o -> rechazar(o.operacion(), solicitante, RechazoFirma.de(CodigoRechazoFirma.ESTADO_INVALIDO)))
                .orElseGet(() -> new ResultadoFirmaOperacion(id, null, Resultado.RECHAZADA, null, null,
                        CodigoRechazoFirma.OPERACION_NO_ENCONTRADA,
                        CodigoRechazoFirma.OPERACION_NO_ENCONTRADA.mensaje()));
    }

    private Operacion releer(UUID id, SolicitanteFirma solicitante, Operacion porDefecto) {
        try {
            return repositorio.buscar(id, solicitante.empresaId()).map(OperacionConFirmas::operacion)
                    .orElse(porDefecto);
        } catch (RuntimeException e) {
            LOG.warn("No se pudo releer la operación {}", id, e);
            return porDefecto;
        }
    }

    /** El código de negocio se informa aunque falle el registro en el historial. */
    private ResultadoFirmaOperacion rechazar(Operacion operacion, SolicitanteFirma solicitante, RechazoFirma rechazo) {
        try {
            repositorio.registrarEvento(
                    operacion.eventoFirmaRechazada(solicitante.usuarioId(), rechazo.codigo(), reloj.instant()));
        } catch (RuntimeException e) {
            LOG.warn("No se pudo registrar el rechazo {} de la operación {} en el historial", rechazo.codigo(),
                    operacion.id(), e);
        }
        return new ResultadoFirmaOperacion(operacion.id(), operacion.numero(), Resultado.RECHAZADA,
                operacion.estado(), null, rechazo.codigo(), rechazo.mensaje());
    }
}
