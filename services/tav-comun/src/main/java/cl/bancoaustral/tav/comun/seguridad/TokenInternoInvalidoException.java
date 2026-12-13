package cl.bancoaustral.tav.comun.seguridad;

/** El JWT interno falta o no es válido. El filtro responde 401 TOKEN_INTERNO_INVALIDO. */
public class TokenInternoInvalidoException extends RuntimeException {
    public TokenInternoInvalidoException(String motivo) {
        super(motivo);
    }
}
