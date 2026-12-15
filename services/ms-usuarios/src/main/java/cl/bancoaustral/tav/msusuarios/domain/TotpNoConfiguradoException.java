package cl.bancoaustral.tav.msusuarios.domain;

/** El usuario no existe, está inactivo o no tiene una semilla TOTP utilizable. */
public class TotpNoConfiguradoException extends RuntimeException {
    public TotpNoConfiguradoException() {
        super("El usuario no tiene token virtual configurado");
    }
}
