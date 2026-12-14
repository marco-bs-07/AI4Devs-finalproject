package cl.bancoaustral.tav.msoperaciones.domain;

/** El banco no participa en LBTR → 422 BANCO_NO_PARTICIPA. */
public class BancoNoParticipaException extends ErrorNegocioException {

    public BancoNoParticipaException() {
        super("BANCO_NO_PARTICIPA", "bancoAbonoCodigo", "El banco no participa en LBTR");
    }

    @Override
    public boolean esDeSolicitud() {
        return false;
    }
}
