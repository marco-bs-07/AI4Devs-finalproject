package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.domain.Anulacion;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de la anulación (HU-07). Cada método es una transacción propia (ADR-0005). */
public interface AnulacionRepositoryPort {

    /** La operación, solo si es de la empresa; vacío si no existe o es de otra empresa. */
    Optional<Operacion> buscar(UUID operacionId, UUID empresaId);

    /**
     * Guarda la operación ANULADA y el evento, solo si sigue en la versión leída y en un estado anulable.
     *
     * @throws ConflictoDeVersionException si otra transacción la cambió entre la lectura y el guardado
     */
    void guardar(Anulacion anulacion, int versionLeida);

    final class ConflictoDeVersionException extends RuntimeException {
        public ConflictoDeVersionException(UUID operacionId) {
            super("Conflicto de versión en la operación " + operacionId);
        }
    }
}
