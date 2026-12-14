package cl.bancoaustral.tav.msoperaciones.application.port.out;

import java.time.LocalDate;

/** Calendario de días hábiles (ms-feriados, GET /dias-habiles/{fecha}). */
public interface CalendarioPort {

    /**
     * @return true si la fecha es hábil.
     * @throws cl.bancoaustral.tav.msoperaciones.domain.FechaFueraDeRangoException si el calendario no cubre la fecha
     * @throws cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException si el servicio no responde
     */
    boolean esHabil(LocalDate fecha);
}
