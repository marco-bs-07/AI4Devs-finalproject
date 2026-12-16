package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.util.List;
import java.util.Objects;

/** Detalle de una operación (HU-06): sus firmas aceptadas y el historial completo en orden cronológico. */
public record DetalleOperacion(Operacion operacion, List<Firma> firmas, List<EventoHistorial> historial) {

    public DetalleOperacion {
        Objects.requireNonNull(operacion, "operacion");
        firmas = List.copyOf(firmas);
        historial = List.copyOf(historial);
    }
}
