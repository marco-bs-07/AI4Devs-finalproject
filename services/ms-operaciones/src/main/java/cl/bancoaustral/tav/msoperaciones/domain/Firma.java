package cl.bancoaustral.tav.msoperaciones.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Firma aceptada de un apoderado (operaciones.firma). Las rechazadas solo quedan en el historial. */
public record Firma(UUID id, UUID operacionId, UUID usuarioId, Rut rutFirmante, TipoFirma resultado,
        String grupoCompletado, Instant firmadoEn) {

    public Firma {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(operacionId, "operacionId");
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(rutFirmante, "rutFirmante");
        Objects.requireNonNull(resultado, "resultado");
        Objects.requireNonNull(firmadoEn, "firmadoEn");
        if ((resultado == TipoFirma.COMPLETA) != (grupoCompletado != null)) {
            throw new IllegalArgumentException("Solo una firma COMPLETA lleva grupo completado");
        }
    }
}
