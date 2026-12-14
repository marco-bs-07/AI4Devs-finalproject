package cl.bancoaustral.tav.simcorecuentas.domain;

public class CoreSinRespuestaException extends RuntimeException {
    public CoreSinRespuestaException() {
        super("El core no respondió a tiempo");
    }
}
