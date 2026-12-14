package cl.bancoaustral.tav.simcorecuentas.domain;

public class RutInvalidoException extends RuntimeException {
    public RutInvalidoException() {
        super("RUT inválido");
    }
}
