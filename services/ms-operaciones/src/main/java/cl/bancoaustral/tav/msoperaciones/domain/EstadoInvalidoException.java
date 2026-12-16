package cl.bancoaustral.tav.msoperaciones.domain;

/**
 * La operación no está en un estado que admita la acción pedida (HU-07): la capa web la traduce a
 * 409 ESTADO_INVALIDO (decisión D1), con el motivo como detalle.
 */
public class EstadoInvalidoException extends ErrorNegocioException {

    public EstadoInvalidoException(String mensaje) {
        super("ESTADO_INVALIDO", null, mensaje);
    }

    @Override
    public boolean esDeSolicitud() {
        return false;
    }
}
