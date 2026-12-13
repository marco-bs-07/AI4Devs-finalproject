package cl.bancoaustral.tav.msferiados.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.errores.ErrorCampo;
import cl.bancoaustral.tav.comun.errores.Problemas;
import cl.bancoaustral.tav.msferiados.domain.CalendarioNoDisponibleException;
import cl.bancoaustral.tav.msferiados.domain.RangoInvalidoException;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Excepciones de dominio de ms-feriados → RFC 7807 (antes que el manejador común de tav-comun). */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ManejadorErroresFeriados {

    @ExceptionHandler(RangoInvalidoException.class)
    public ResponseEntity<ProblemDetail> rango(RangoInvalidoException ex) {
        return responder(ErrorApi.solicitudInvalida(List.of(new ErrorCampo("hasta", "RANGO_INVALIDO"))));
    }

    @ExceptionHandler(CalendarioNoDisponibleException.class)
    public ResponseEntity<ProblemDetail> calendario(CalendarioNoDisponibleException ex) {
        return responder(new ErrorApi(HttpStatus.UNPROCESSABLE_ENTITY, "CALENDARIO_NO_DISPONIBLE",
                "Calendario no disponible", ex.getMessage()));
    }

    private static ResponseEntity<ProblemDetail> responder(ErrorApi error) {
        ProblemDetail problema = Problemas.desde(error);
        return ResponseEntity.status(problema.getStatus()).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problema);
    }
}
