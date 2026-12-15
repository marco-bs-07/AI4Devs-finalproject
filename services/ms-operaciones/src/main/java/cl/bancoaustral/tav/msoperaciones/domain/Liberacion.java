package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;

/**
 * Una transición de la liberación: la operación con su nuevo estado y, si cambió el estado de negocio, el evento del
 * historial (nulo al pasar a EN_PROCESO o al volver a SIN_CARGO, que no cambian el estado).
 */
public record Liberacion(Operacion operacion, EventoHistorial evento) {

    public Liberacion {
        Objects.requireNonNull(operacion, "operacion");
    }
}
