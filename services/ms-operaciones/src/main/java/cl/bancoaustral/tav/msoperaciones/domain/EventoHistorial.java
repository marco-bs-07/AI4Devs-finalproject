package cl.bancoaustral.tav.msoperaciones.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Entrada inmutable del historial de una operación. El usuario es nulo si el evento lo genera un job. */
public record EventoHistorial(UUID id, UUID operacionId, EstadoOperacion estadoAnterior, EstadoOperacion estadoNuevo,
        TipoEvento evento, UUID usuarioId, String detalle, Instant ocurridoEn) {

    public EventoHistorial {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(operacionId, "operacionId");
        Objects.requireNonNull(estadoNuevo, "estadoNuevo");
        Objects.requireNonNull(evento, "evento");
        Objects.requireNonNull(ocurridoEn, "ocurridoEn");
    }
}
