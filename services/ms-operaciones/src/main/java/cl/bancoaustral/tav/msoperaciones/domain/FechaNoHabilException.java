package cl.bancoaustral.tav.msoperaciones.domain;

/** La fecha de curse no es un día hábil → 400 FECHA_NO_HABIL. */
public class FechaNoHabilException extends ErrorNegocioException {

    public FechaNoHabilException() {
        super("FECHA_NO_HABIL", "fechaCurse", "La fecha de curse no es un día hábil");
    }

    @Override
    public boolean esDeSolicitud() {
        return true;
    }
}
