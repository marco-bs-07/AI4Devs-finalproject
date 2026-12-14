package cl.bancoaustral.tav.msbancos.domain;

public class BancoNoEncontradoException extends RuntimeException {
    public BancoNoEncontradoException(String codigo) {
        super("No existe el banco " + codigo);
    }
}
