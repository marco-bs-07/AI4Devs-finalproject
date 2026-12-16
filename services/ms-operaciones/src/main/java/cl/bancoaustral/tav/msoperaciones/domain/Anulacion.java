package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;

/** La anulación de una operación (HU-07): la operación ANULADA y el evento ANULACION del historial. */
public record Anulacion(Operacion operacion, EventoHistorial evento) {

    public Anulacion {
        Objects.requireNonNull(operacion, "operacion");
        Objects.requireNonNull(evento, "evento");
    }
}
