package cl.bancoaustral.tav.msoperaciones.domain;

import java.time.LocalDate;

/** Fecha de curse (RN-04): entre hoy y hoy + 15 días corridos, ambos incluidos. "Hoy" es la fecha de Chile. */
public record FechaCurse(LocalDate valor) {

    public static final int DIAS_VENTANA = 15;

    public FechaCurse {
        if (valor == null) {
            throw new IllegalArgumentException("Fecha de curse obligatoria");
        }
    }

    public static FechaCurse de(LocalDate fecha, LocalDate hoy) {
        if (fecha.isBefore(hoy) || fecha.isAfter(hoy.plusDays(DIAS_VENTANA))) {
            throw new FechaFueraDeRangoException();
        }
        return new FechaCurse(fecha);
    }

    public boolean esHoy(LocalDate hoy) {
        return valor.equals(hoy);
    }
}
