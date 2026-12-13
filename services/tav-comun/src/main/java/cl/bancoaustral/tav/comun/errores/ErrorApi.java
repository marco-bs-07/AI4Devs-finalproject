package cl.bancoaustral.tav.comun.errores;

import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Error de la API con código de negocio. El manejador común lo traduce a RFC 7807
 * (application/problem+json) con las propiedades {@code codigo} y {@code errores}.
 */
public class ErrorApi extends RuntimeException {

    private final HttpStatus status;
    private final String codigo;
    private final String titulo;
    private final List<ErrorCampo> errores;

    public ErrorApi(HttpStatus status, String codigo, String titulo, String detalle, List<ErrorCampo> errores) {
        super(detalle != null ? detalle : titulo);
        this.status = status;
        this.codigo = codigo;
        this.titulo = titulo;
        this.errores = errores == null ? List.of() : List.copyOf(errores);
    }

    public ErrorApi(HttpStatus status, String codigo, String titulo, String detalle) {
        this(status, codigo, titulo, detalle, List.of());
    }

    public static ErrorApi solicitudInvalida(List<ErrorCampo> errores) {
        return new ErrorApi(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Solicitud inválida",
                "Revise los campos indicados", errores);
    }

    public static ErrorApi accesoDenegado(String detalle) {
        return new ErrorApi(HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado", detalle);
    }

    public HttpStatus status() { return status; }
    public String codigo() { return codigo; }
    public String titulo() { return titulo; }
    public List<ErrorCampo> errores() { return errores; }
}
