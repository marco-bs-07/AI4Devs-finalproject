package cl.bancoaustral.tav.msferiados.domain;

public class RangoInvalidoException extends RuntimeException {
    public RangoInvalidoException(String mensaje) {
        super(mensaje);
    }
}
