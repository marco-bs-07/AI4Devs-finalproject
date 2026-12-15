package cl.bancoaustral.tav.msoperaciones.application;

/** Lote vacío, con más de 10 operaciones o con IDs repetidos (RN-14) → 400 LOTE_INVALIDO. */
public class LoteInvalidoException extends RuntimeException {

    public LoteInvalidoException(String mensaje) {
        super(mensaje);
    }
}
