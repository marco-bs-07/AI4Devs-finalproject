package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.domain.Caducidad;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de la caducidad (HU-08). Cada método es una transacción propia (ADR-0005). */
public interface CaducidadRepositoryPort {

    /** Ids de las operaciones caducables con fecha de curse hasta {@code hoy}, por fecha y número. */
    List<UUID> candidatas(LocalDate hoy);

    /** La operación, de cualquier empresa (lo invoca el job); vacío si no existe. */
    Optional<Operacion> buscar(UUID operacionId);

    /**
     * Guarda la operación CADUCADA y el evento, solo si sigue en la versión leída y en un estado caducable.
     *
     * @throws ConflictoDeVersionException si otra transacción la cambió entre la lectura y el guardado
     */
    void guardar(Caducidad caducidad, int versionLeida);

    final class ConflictoDeVersionException extends RuntimeException {
        public ConflictoDeVersionException(UUID operacionId) {
            super("Conflicto de versión en la operación " + operacionId);
        }
    }
}
