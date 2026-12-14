package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.List;

/** Uno o más campos inválidos (400). Se informan todos juntos en errores[]. */
public class SolicitudInvalidaException extends RuntimeException {

    private final List<ErrorDeCampo> errores;

    public SolicitudInvalidaException(List<ErrorDeCampo> errores) {
        super("Solicitud inválida");
        if (errores == null || errores.isEmpty()) {
            throw new IllegalArgumentException("Se requiere al menos un error");
        }
        this.errores = List.copyOf(errores);
    }

    public List<ErrorDeCampo> errores() {
        return errores;
    }
}
