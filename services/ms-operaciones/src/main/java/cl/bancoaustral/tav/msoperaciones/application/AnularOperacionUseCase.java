package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.AnulacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.AnulacionRepositoryPort.ConflictoDeVersionException;
import cl.bancoaustral.tav.msoperaciones.domain.Anulacion;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoInvalidoException;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Anulación de una operación (HU-07, RN-07 y RN-20). Exige ANULAR antes de leer, lee solo dentro de la empresa
 * activa y guarda con control de versión. Ante un conflicto (una firma o una liberación concurrente) relee una vez
 * y decide con el estado nuevo (S1). No llama a ningún servicio externo: solo se anula sin cargo (S2).
 */
public class AnularOperacionUseCase {

    static final String CAMBIO_CONCURRENTE = "La operación cambió; actualice el detalle";

    private static final Logger LOG = LoggerFactory.getLogger(AnularOperacionUseCase.class);

    private final AnulacionRepositoryPort repositorio;
    private final Clock reloj;

    public AnularOperacionUseCase(AnulacionRepositoryPort repositorio, Clock reloj) {
        this.repositorio = repositorio;
        this.reloj = reloj;
    }

    public void autorizar(SolicitanteAnulacion solicitante) {
        if (!solicitante.puedeAnular()) {
            throw new SinFuncionalidadException(SolicitanteAnulacion.FUNCIONALIDAD);
        }
    }

    public Operacion anular(SolicitanteAnulacion solicitante, UUID operacionId) {
        autorizar(solicitante);
        for (int intento = 0; intento < 2; intento++) {
            Operacion operacion = repositorio.buscar(operacionId, solicitante.empresaId())
                    .orElseThrow(OperacionNoEncontradaException::new);
            Instant ahora = reloj.instant();
            Optional<String> rechazo = operacion.rechazoDeAnulacion(ahora);
            if (rechazo.isPresent()) {
                throw new EstadoInvalidoException(rechazo.get());
            }
            Anulacion anulacion = operacion.anular(solicitante.usuarioId(), ahora);
            try {
                repositorio.guardar(anulacion, operacion.version());
            } catch (ConflictoDeVersionException e) {
                continue; // otra transacción la cambió: se relee y se valida de nuevo
            }
            LOG.info("Operación {} (N° {}) anulada", operacion.id(), operacion.numero());
            return anulacion.operacion();
        }
        throw new EstadoInvalidoException(CAMBIO_CONCURRENTE);
    }
}
