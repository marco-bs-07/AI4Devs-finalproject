package cl.bancoaustral.tav.msoperaciones.domain;

/** La cuenta abono no puede ser la misma cuenta cargo → 422 CUENTA_ABONO_IGUAL_CARGO. */
public class CuentaAbonoIgualCargoException extends ErrorNegocioException {

    public CuentaAbonoIgualCargoException() {
        super("CUENTA_ABONO_IGUAL_CARGO", "cuentaAbono", "La cuenta abono no puede ser la misma cuenta cargo");
    }

    @Override
    public boolean esDeSolicitud() {
        return false;
    }
}
