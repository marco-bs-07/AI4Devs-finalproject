package cl.bancoaustral.tav.msusuarios.domain;

public class RutInvalidoException extends RuntimeException {
    public RutInvalidoException() {
        super("RUT inválido");
    }
}
