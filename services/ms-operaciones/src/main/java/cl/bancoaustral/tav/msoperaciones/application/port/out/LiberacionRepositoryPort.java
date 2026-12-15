package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.domain.Liberacion;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistencia de la liberación (HU-05). Cada método es una transacción propia (ADR-0005): un fallo no afecta al
 * resto del lote, y el paso a EN_PROCESO queda confirmado antes de llamar al core.
 */
public interface LiberacionRepositoryPort {

    /** La operación, solo si es de la empresa; vacío si no existe o es de otra empresa. */
    Optional<Operacion> buscar(UUID operacionId, UUID empresaId);

    /**
     * Guarda el nuevo estado (y el evento, si lo hay), solo si la operación sigue en la versión leída.
     *
     * @throws ConflictoDeVersionException si otra transacción la cambió entre la lectura y el guardado
     */
    void guardar(Liberacion liberacion, int versionLeida);

    /** Bandeja: FIRMADA con cargo SIN_CARGO de la empresa, con fecha de curse desde {@code desde}, por fecha y número. */
    List<Operacion> bandeja(UUID empresaId, LocalDate desde);

    final class ConflictoDeVersionException extends RuntimeException {
        public ConflictoDeVersionException(UUID operacionId) {
            super("Conflicto de versión en la operación " + operacionId);
        }
    }
}
