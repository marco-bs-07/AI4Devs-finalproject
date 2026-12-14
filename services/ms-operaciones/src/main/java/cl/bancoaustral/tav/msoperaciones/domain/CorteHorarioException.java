package cl.bancoaustral.tav.msoperaciones.domain;

/** Desde las 16:00 la fecha de curse debe ser un día hábil posterior a hoy → 422 CORTE_HORARIO. */
public class CorteHorarioException extends ErrorNegocioException {

    public CorteHorarioException() {
        super("CORTE_HORARIO", "fechaCurse", "Desde las 16:00 la fecha de curse debe ser un día hábil posterior a hoy");
    }

    @Override
    public boolean esDeSolicitud() {
        return false;
    }
}
