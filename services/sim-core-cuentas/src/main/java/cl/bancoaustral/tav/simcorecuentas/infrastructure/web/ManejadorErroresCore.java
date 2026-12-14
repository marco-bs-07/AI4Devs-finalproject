package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import cl.bancoaustral.tav.simcorecuentas.domain.CargoInconsistenteException;
import cl.bancoaustral.tav.simcorecuentas.domain.CargoNoEncontradoException;
import cl.bancoaustral.tav.simcorecuentas.domain.CargoReversadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.CoreSinRespuestaException;
import cl.bancoaustral.tav.simcorecuentas.domain.CuentaNoEncontradaException;
import cl.bancoaustral.tav.simcorecuentas.domain.RutInvalidoException;
import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.errores.ErrorCampo;
import cl.bancoaustral.tav.comun.errores.Problemas;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Excepciones de dominio del core → RFC 7807 (antes que el manejador común de tav-comun). */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ManejadorErroresCore {

    @ExceptionHandler(RutInvalidoException.class)
    public ResponseEntity<ProblemDetail> rut(RutInvalidoException ex) {
        return responder(ErrorApi.solicitudInvalida(List.of(new ErrorCampo("rutTitular", "VALOR_INVALIDO"))));
    }

    @ExceptionHandler(CuentaNoEncontradaException.class)
    public ResponseEntity<ProblemDetail> cuenta(CuentaNoEncontradaException ex) {
        return responder(new ErrorApi(HttpStatus.NOT_FOUND, "CUENTA_NO_ENCONTRADA", "Cuenta no encontrada",
                ex.getMessage()));
    }

    @ExceptionHandler(CargoNoEncontradoException.class)
    public ResponseEntity<ProblemDetail> cargo(CargoNoEncontradoException ex) {
        return responder(new ErrorApi(HttpStatus.NOT_FOUND, "CARGO_NO_ENCONTRADO", "Cargo no encontrado",
                ex.getMessage()));
    }

    @ExceptionHandler(CargoInconsistenteException.class)
    public ResponseEntity<ProblemDetail> inconsistente(CargoInconsistenteException ex) {
        return responder(new ErrorApi(HttpStatus.CONFLICT, "CARGO_INCONSISTENTE", "Cargo inconsistente",
                ex.getMessage()));
    }

    @ExceptionHandler(CargoReversadoException.class)
    public ResponseEntity<ProblemDetail> reversado(CargoReversadoException ex) {
        return responder(new ErrorApi(HttpStatus.CONFLICT, "CARGO_REVERSADO", "Cargo reversado", ex.getMessage()));
    }

    @ExceptionHandler(CoreSinRespuestaException.class)
    public ResponseEntity<ProblemDetail> timeout(CoreSinRespuestaException ex) {
        return responder(new ErrorApi(HttpStatus.GATEWAY_TIMEOUT, "TIEMPO_EXCEDIDO", "Tiempo excedido",
                ex.getMessage()));
    }

    private static ResponseEntity<ProblemDetail> responder(ErrorApi error) {
        ProblemDetail problema = Problemas.desde(error);
        return ResponseEntity.status(problema.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problema);
    }
}
