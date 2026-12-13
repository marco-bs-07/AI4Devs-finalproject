package cl.bancoaustral.tav.comun.errores;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;

/** Construye ProblemDetail RFC 7807 con el formato común del proyecto (readme §4). */
public final class Problemas {

    private Problemas() {}

    public static ProblemDetail crear(HttpStatus status, String codigo, String titulo, String detalle,
                                      List<ErrorCampo> errores) {
        ProblemDetail problema = ProblemDetail.forStatus(status);
        problema.setType(URI.create("https://bancoaustral.cl/errores/"
                + codigo.toLowerCase(Locale.ROOT).replace('_', '-')));
        problema.setTitle(titulo);
        if (detalle != null) {
            problema.setDetail(detalle);
        }
        problema.setProperty("codigo", codigo);
        if (errores != null && !errores.isEmpty()) {
            problema.setProperty("errores", errores);
        }
        return problema;
    }

    public static ProblemDetail desde(ErrorApi error) {
        return crear(error.status(), error.codigo(), error.titulo(), error.getMessage(), error.errores());
    }
}
