package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import cl.bancoaustral.tav.msoperaciones.domain.FirmaAceptada;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de la firma (HU-04). Cada método es una transacción propia: un fallo no afecta al resto del lote. */
public interface FirmaRepositoryPort {

    /** La operación y sus firmas, solo si es de la empresa; vacío si no existe o es de otra empresa. */
    Optional<OperacionConFirmas> buscar(UUID operacionId, UUID empresaId);

    /**
     * Guarda la firma, el nuevo estado y el evento, solo si la operación sigue en la versión leída.
     *
     * @throws ConflictoDeVersionException si otra firma la cambió entre la lectura y el guardado
     * @throws FirmaDuplicadaException si el mismo usuario ya tiene una firma (UNIQUE operacion_id, usuario_id)
     */
    void guardarFirma(FirmaAceptada firma, int versionLeida);

    /** Guarda un evento del historial (FIRMA_RECHAZADA) en su propia transacción. */
    void registrarEvento(EventoHistorial evento);

    /**
     * Bandeja de firma: REGISTRADA y FIRMA_PARCIAL de la empresa, con fecha de curse desde {@code desde} y sin firma
     * del usuario, por fecha de curse y número.
     */
    List<Operacion> bandejaFirma(UUID empresaId, UUID usuarioId, LocalDate desde);

    record OperacionConFirmas(Operacion operacion, List<Firma> firmas) {
        public OperacionConFirmas {
            firmas = List.copyOf(firmas);
        }
    }

    final class ConflictoDeVersionException extends RuntimeException {
        public ConflictoDeVersionException(UUID operacionId) {
            super("Conflicto de versión en la operación " + operacionId);
        }
    }

    final class FirmaDuplicadaException extends RuntimeException {
        public FirmaDuplicadaException(UUID operacionId) {
            super("Firma duplicada en la operación " + operacionId);
        }
    }
}
