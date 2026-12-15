package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;

/** Lo que produce una firma aceptada: la operación con su nuevo estado, la firma y el evento del historial. */
public record FirmaAceptada(Operacion operacion, Firma firma, EventoHistorial evento) {

    public FirmaAceptada {
        Objects.requireNonNull(operacion, "operacion");
        Objects.requireNonNull(firma, "firma");
        Objects.requireNonNull(evento, "evento");
    }
}
