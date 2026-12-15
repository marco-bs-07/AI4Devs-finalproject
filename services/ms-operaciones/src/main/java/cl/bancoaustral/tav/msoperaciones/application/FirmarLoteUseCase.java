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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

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
 */
public class FirmarLoteUseCase {

    public static final String FUNCIONALIDAD = "FIRMAR";
    public static final int MAXIMO_LOTE = 10;

    private final FirmaRepositoryPort repositorio;
    private final PoderesPort poderes;
    private final Clock reloj;

    public FirmarLoteUseCase(FirmaRepositoryPort repositorio, PoderesPort poderes, Clock reloj) {
        this.repositorio = repositorio;
        this.poderes = poderes;
        this.reloj = reloj;
    }

    public void autorizar(SolicitanteFirma solicitante) {
        if (!solicitante.puedeFirmar()) {
            throw new SinFuncionalidadException(FUNCIONALIDAD);
        }
    }

    public ResultadoLoteFirma ejecutar(SolicitanteFirma solicitante, List<UUID> operacionIds) {
        autorizar(solicitante);
        validarLote(operacionIds);
        var lote = new EstadoLote();
        List<ResultadoFirmaOperacion> resultados = new ArrayList<>();
        for (UUID id : operacionIds) {
            resultados.add(firmarUna(solicitante, id, lote));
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

    /** El simulador ya falló en este lote: no se le vuelve a llamar. */
    private static final class EstadoLote {
        boolean simuladorCaido;
    }

    private ResultadoFirmaOperacion firmarUna(SolicitanteFirma solicitante, UUID id, EstadoLote lote) {
        for (int intento = 0; intento < 2; intento++) {
            Optional<OperacionConFirmas> leida = repositorio.buscar(id, solicitante.empresaId());
            if (leida.isEmpty()) {
                var rechazo = RechazoFirma.de(CodigoRechazoFirma.OPERACION_NO_ENCONTRADA);
                return new ResultadoFirmaOperacion(id, null, Resultado.RECHAZADA, null, null, rechazo.codigo(),
                        rechazo.mensaje());
            }
            Operacion operacion = leida.get().operacion();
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
                repositorio.guardarFirma(aceptada, operacion.version());
            } catch (ConflictoDeVersionException e) {
                continue; // otra firma la cambió: se relee y se vuelve a evaluar con los firmantes nuevos
            } catch (FirmaDuplicadaException e) {
                return rechazar(operacion, solicitante, RechazoFirma.de(CodigoRechazoFirma.FIRMA_DUPLICADA));
            }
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

    private ResultadoFirmaOperacion rechazar(Operacion operacion, SolicitanteFirma solicitante, RechazoFirma rechazo) {
        repositorio.registrarEvento(
                operacion.eventoFirmaRechazada(solicitante.usuarioId(), rechazo.codigo(), reloj.instant()));
        return new ResultadoFirmaOperacion(operacion.id(), operacion.numero(), Resultado.RECHAZADA,
                operacion.estado(), null, rechazo.codigo(), rechazo.mensaje());
    }
}
