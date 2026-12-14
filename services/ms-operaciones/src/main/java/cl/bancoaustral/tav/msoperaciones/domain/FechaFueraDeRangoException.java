package cl.bancoaustral.tav.msoperaciones.domain;

/** La fecha de curse debe estar entre hoy y hoy + 15 días → 400 FECHA_FUERA_RANGO. */
public class FechaFueraDeRangoException extends ErrorNegocioException {

    public FechaFueraDeRangoException() {
        super("FECHA_FUERA_RANGO", "fechaCurse", "La fecha de curse debe estar entre hoy y hoy + 15 días");
    }

    @Override
    public boolean esDeSolicitud() {
        return true;
    }
}
