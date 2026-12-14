package cl.bancoaustral.tav.msoperaciones.domain;

/** La cuenta cargo no pertenece a la empresa → 422 CUENTA_NO_PERTENECE. */
public class CuentaNoPerteneceException extends ErrorNegocioException {

    public CuentaNoPerteneceException() {
        super("CUENTA_NO_PERTENECE", "cuentaCargo", "La cuenta cargo no pertenece a la empresa");
    }

    @Override
    public boolean esDeSolicitud() {
        return false;
    }
}
