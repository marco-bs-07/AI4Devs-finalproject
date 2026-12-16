package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;

/** La caducidad de una operación (HU-08): la operación CADUCADA y el evento CADUCIDAD del historial. */
public record Caducidad(Operacion operacion, EventoHistorial evento) {

    public Caducidad {
        Objects.requireNonNull(operacion, "operacion");
        Objects.requireNonNull(evento, "evento");
    }
}
