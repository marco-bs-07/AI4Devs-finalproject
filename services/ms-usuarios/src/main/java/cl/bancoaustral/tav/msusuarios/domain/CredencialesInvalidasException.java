package cl.bancoaustral.tav.msusuarios.domain;

/** Misma excepción para RUT inexistente, usuario inactivo o contraseña errónea: no revela cuál falló. */
public class CredencialesInvalidasException extends RuntimeException {
    public CredencialesInvalidasException() {
        super("RUT o contraseña incorrectos");
    }
}
