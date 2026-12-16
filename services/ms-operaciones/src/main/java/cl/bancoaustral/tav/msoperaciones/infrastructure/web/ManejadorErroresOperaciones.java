package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.errores.ErrorCampo;
import cl.bancoaustral.tav.comun.errores.Problemas;
import cl.bancoaustral.tav.msoperaciones.application.LoteInvalidoException;
import cl.bancoaustral.tav.msoperaciones.application.OperacionNoEncontradaException;
import cl.bancoaustral.tav.msoperaciones.application.SinFuncionalidadException;
import cl.bancoaustral.tav.msoperaciones.domain.ErrorDeCampo;
import cl.bancoaustral.tav.msoperaciones.domain.ErrorNegocioException;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoInvalidoException;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import cl.bancoaustral.tav.msoperaciones.domain.SolicitudInvalidaException;
import java.util.List;
import java.util.Set;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Errores de ms-operaciones → RFC 7807 con codigo y errores[] (readme §4), antes que el manejador común. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ManejadorErroresOperaciones {

    /** Con un solo error de uno de estos códigos, el codigo de primer nivel es ese (ejemplo de §4). */
    static final Set<String> CODIGOS_DE_NEGOCIO =
            Set.of("RUT_INVALIDO", "MONTO_INVALIDO", "FECHA_FUERA_RANGO", "FECHA_NO_HABIL");

    @ExceptionHandler(SolicitudInvalidaException.class)
    public ResponseEntity<ProblemDetail> solicitud(SolicitudInvalidaException ex) {
        return responder(invalida(ex.errores()));
    }

    @ExceptionHandler(ErrorNegocioException.class)
    public ResponseEntity<ProblemDetail> negocio(ErrorNegocioException ex) {
        var errores = ex.campo() == null ? List.<ErrorDeCampo>of() : List.of(new ErrorDeCampo(ex.campo(), ex.codigo()));
        if (ex.esDeSolicitud()) {
            return responder(invalida(errores));
        }
        return responder(new ErrorApi(HttpStatus.UNPROCESSABLE_ENTITY, ex.codigo(), "Regla de negocio no cumplida",
                ex.getMessage(), campos(errores)));
    }

    /** HU-07 (D1): el estado de la operación no admite la acción → 409, con el motivo como detail. */
    @ExceptionHandler(EstadoInvalidoException.class)
    public ResponseEntity<ProblemDetail> estadoInvalido(EstadoInvalidoException ex) {
        return responder(new ErrorApi(HttpStatus.CONFLICT, ex.codigo(), "Estado no válido", ex.getMessage()));
    }

    @ExceptionHandler(SinFuncionalidadException.class)
    public ResponseEntity<ProblemDetail> sinFuncionalidad(SinFuncionalidadException ex) {
        return responder(new ErrorApi(HttpStatus.FORBIDDEN, "SIN_FUNCIONALIDAD", "Sin funcionalidad",
                ex.getMessage()));
    }

    /** HU-06: la operación no existe o es de otra empresa (no se distinguen). */
    @ExceptionHandler(OperacionNoEncontradaException.class)
    public ResponseEntity<ProblemDetail> noEncontrada(OperacionNoEncontradaException ex) {
        return responder(new ErrorApi(HttpStatus.NOT_FOUND, "OPERACION_NO_ENCONTRADA", "Operación no encontrada",
                "La operación no existe"));
    }

    /** HU-04: lote vacío, de más de 10, con repetidas o mal formado. */
    @ExceptionHandler(LoteInvalidoException.class)
    public ResponseEntity<ProblemDetail> loteInvalido(LoteInvalidoException ex) {
        return responder(new ErrorApi(HttpStatus.BAD_REQUEST, "LOTE_INVALIDO", "Lote inválido", ex.getMessage(),
                List.of(new ErrorCampo("operacionIds", "LOTE_INVALIDO"))));
    }

    /** Una dependencia remota o la base de datos (sin conexión en el plazo del pool) no respondió. */
    @ExceptionHandler({ServicioNoDisponibleException.class, CannotCreateTransactionException.class})
    public ResponseEntity<ProblemDetail> servicio(RuntimeException ex) {
        return responder(new ErrorApi(HttpStatus.SERVICE_UNAVAILABLE, "SERVICIO_NO_DISPONIBLE",
                "Servicio no disponible", "Intente nuevamente en unos minutos"));
    }

    static ErrorApi invalida(List<ErrorDeCampo> errores) {
        String codigo = errores.size() == 1 && CODIGOS_DE_NEGOCIO.contains(errores.getFirst().codigo())
                ? errores.getFirst().codigo() : "SOLICITUD_INVALIDA";
        return new ErrorApi(HttpStatus.BAD_REQUEST, codigo, "Solicitud inválida", "Revise los campos indicados",
                campos(errores));
    }

    private static List<ErrorCampo> campos(List<ErrorDeCampo> errores) {
        return errores.stream().map(e -> new ErrorCampo(e.campo(), e.codigo())).toList();
    }

    private static ResponseEntity<ProblemDetail> responder(ErrorApi error) {
        ProblemDetail problema = Problemas.desde(error);
        return ResponseEntity.status(problema.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problema);
    }
}
