package cl.bancoaustral.tav.msusuarios.domain;

/** La semilla TOTP cifrada no se puede descifrar (otra clave, otro usuario o datos corruptos). */
public class SemillaIlegibleException extends RuntimeException {
    public SemillaIlegibleException() {
        super("Semilla TOTP ilegible");
    }
}
