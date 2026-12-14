package cl.bancoaustral.tav.msoperaciones.domain;

/**
 * Regla de negocio violada, con el código de §4 y el campo afectado (puede ser nulo). Las subclases fijan si es
 * un error de la solicitud (400) o una regla de negocio (422); la traducción a HTTP la hace la capa web.
 */
public abstract class ErrorNegocioException extends RuntimeException {

    private final String codigo;
    private final String campo;

    protected ErrorNegocioException(String codigo, String campo, String mensaje) {
        super(mensaje);
        this.codigo = codigo;
        this.campo = campo;
    }

    public String codigo() {
        return codigo;
    }

    public String campo() {
        return campo;
    }

    /** true: 400 (dato inválido); false: 422 (regla de negocio sobre datos válidos). */
    public abstract boolean esDeSolicitud();
}
