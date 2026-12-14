package cl.bancoaustral.tav.msferiados.infrastructure.web;

import cl.bancoaustral.tav.msferiados.application.ConsultarDiaHabilUseCase;
import cl.bancoaustral.tav.msferiados.application.ConsultarFeriadosUseCase;
import cl.bancoaustral.tav.msferiados.domain.RangoFechas;
import io.swagger.v3.oas.annotations.Operation;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints internos de ms-feriados (readme §2.2). Exigen JWT interno de usuario. */
@RestController
public class FeriadosController {

    private final ConsultarFeriadosUseCase consultarFeriados;
    private final ConsultarDiaHabilUseCase consultarDiaHabil;

    public FeriadosController(ConsultarFeriadosUseCase consultarFeriados, ConsultarDiaHabilUseCase consultarDiaHabil) {
        this.consultarFeriados = consultarFeriados;
        this.consultarDiaHabil = consultarDiaHabil;
    }

    @Operation(summary = "Feriados del rango [desde, hasta], ordenados por fecha")
    @GetMapping("/feriados")
    public List<FeriadoResponse> feriados(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate desde,
                                          @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate hasta) {
        return consultarFeriados.ejecutar(new RangoFechas(desde, hasta)).stream().map(FeriadoResponse::de).toList();
    }

    @Operation(summary = "Indica si la fecha es hábil (RN-05) y, si no, el motivo")
    @GetMapping("/dias-habiles/{fecha}")
    public DiaHabilResponse diaHabil(@PathVariable @DateTimeFormat(iso = ISO.DATE) LocalDate fecha) {
        return DiaHabilResponse.de(consultarDiaHabil.ejecutar(fecha));
    }
}
