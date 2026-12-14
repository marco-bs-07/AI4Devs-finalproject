package cl.bancoaustral.tav.comun.errores;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Traduce las excepciones a RFC 7807 con código de negocio. Precedencia mínima: un servicio puede
 * declarar su propio @RestControllerAdvice para casos específicos.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class ManejadorErroresComun {

    private static final Logger log = LoggerFactory.getLogger(ManejadorErroresComun.class);

    @ExceptionHandler(ErrorApi.class)
    public ResponseEntity<ProblemDetail> errorApi(ErrorApi error) {
        return responder(Problemas.desde(error));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> validacion(MethodArgumentNotValidException ex) {
        List<ErrorCampo> errores = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new ErrorCampo(e.getField(), codigoValidacion(e.getCode())))
                .toList();
        return responder(Problemas.desde(ErrorApi.solicitudInvalida(errores)));
    }

    /** Parámetro de query obligatorio ausente o vacío → {campo, OBLIGATORIO} (antes caía en 500). */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ProblemDetail> parametroAusente(MissingServletRequestParameterException ex) {
        return responder(Problemas.desde(ErrorApi.solicitudInvalida(
                List.of(new ErrorCampo(ex.getParameterName(), "OBLIGATORIO")))));
    }

    /** Parámetro o path variable con formato inválido (fecha, enum, número) → {campo, VALOR_INVALIDO}. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> tipoInvalido(MethodArgumentTypeMismatchException ex) {
        return responder(Problemas.desde(ErrorApi.solicitudInvalida(
                List.of(new ErrorCampo(ex.getName(), "VALOR_INVALIDO")))));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class})
    public ResponseEntity<ProblemDetail> malFormada(Exception ex) {
        return responder(Problemas.crear(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Solicitud inválida",
                "La solicitud está mal formada", List.of()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ProblemDetail> noEncontrado(NoResourceFoundException ex) {
        return responder(Problemas.crear(HttpStatus.NOT_FOUND, "RECURSO_NO_ENCONTRADO", "Recurso no encontrado",
                null, List.of()));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> metodo(HttpRequestMethodNotSupportedException ex) {
        return responder(Problemas.crear(HttpStatus.METHOD_NOT_ALLOWED, "METODO_NO_PERMITIDO",
                "Método no permitido", null, List.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> inesperado(Exception ex) {
        log.error("Error no controlado", ex);
        return responder(Problemas.crear(HttpStatus.INTERNAL_SERVER_ERROR, "ERROR_INTERNO", "Error interno",
                null, List.of()));
    }

    private static String codigoValidacion(String codigoBeanValidation) {
        return switch (codigoBeanValidation == null ? "" : codigoBeanValidation) {
            case "NotBlank", "NotNull", "NotEmpty" -> "OBLIGATORIO";
            case "Size" -> "LONGITUD_INVALIDA";
            default -> "VALOR_INVALIDO";
        };
    }

    private static ResponseEntity<ProblemDetail> responder(ProblemDetail problema) {
        return ResponseEntity.status(problema.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problema);
    }
}
