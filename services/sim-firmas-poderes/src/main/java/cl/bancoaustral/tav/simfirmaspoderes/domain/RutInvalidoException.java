package cl.bancoaustral.tav.simfirmaspoderes.domain;

public class RutInvalidoException extends RuntimeException {
    public RutInvalidoException() {
        super("RUT inválido");
    }
}
