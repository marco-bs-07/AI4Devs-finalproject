package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.errores.ErrorCampo;
import cl.bancoaustral.tav.simfirmaspoderes.application.ComandoEvaluarFirma;
import cl.bancoaustral.tav.simfirmaspoderes.application.EvaluarFirmaUseCase;
import cl.bancoaustral.tav.simfirmaspoderes.application.ListarGruposUseCase;
import cl.bancoaustral.tav.simfirmaspoderes.domain.Evaluacion;
import cl.bancoaustral.tav.simfirmaspoderes.domain.Rut;
import cl.bancoaustral.tav.simfirmaspoderes.domain.RutInvalidoException;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Simulador de Firmas, Sociedades y Poderes (readme §2.2). Exige JWT interno de usuario. Como sistema externo, no
 * valida funcionalidades, pertenencia ni que el firmante sea el usuario del token (spec HU-12b).
 */
@RestController
public class PoderesController {

    private static final Logger log = LoggerFactory.getLogger(PoderesController.class);
    private static final Pattern CUENTA = Pattern.compile("^[0-9]{1,20}$");

    private final EvaluarFirmaUseCase evaluarFirma;
    private final ListarGruposUseCase listarGrupos;

    public PoderesController(EvaluarFirmaUseCase evaluarFirma, ListarGruposUseCase listarGrupos) {
        this.evaluarFirma = evaluarFirma;
        this.listarGrupos = listarGrupos;
    }

    @Operation(summary = "Evalúa una firma con las firmas previas, sin estado: SIN_PODERES, MONTO_EXCEDIDO, "
            + "FIRMA_PARCIAL (grupo pendiente) o FIRMA_COMPLETA (grupo completado). Siempre 200")
    @PostMapping("/poderes/evaluar-firma")
    public EvaluacionResponse evaluar(@Valid @RequestBody EvaluarFirmaRequest request) {
        var errores = new ArrayList<ErrorCampo>();
        Rut firmante = rut(request.rutFirmante(), "rutFirmante", errores);
        var previos = new ArrayList<Rut>();
        var valores = request.firmantesPreviosONada();
        for (int i = 0; i < valores.size(); i++) {
            previos.add(rut(valores.get(i), "firmantesPrevios[" + i + "]", errores));
        }
        if (!errores.isEmpty()) {
            throw ErrorApi.solicitudInvalida(errores);
        }
        Evaluacion evaluacion =
                evaluarFirma.ejecutar(new ComandoEvaluarFirma(request.cuenta(), request.monto(), firmante, previos));
        log.info("Evaluación de firma: cuenta={} monto={} previos={} resultado={} grupo={}",
                enmascarar(request.cuenta()), request.monto(), previos.size(), evaluacion.resultado(),
                evaluacion.grupo());
        log.debug("Evaluación de firma: firmante={}", firmante);
        return EvaluacionResponse.de(evaluacion);
    }

    @Operation(summary = "Grupos de poderes de una cuenta (vigentes y no vigentes) con sus miembros")
    @GetMapping("/poderes/cuentas/{cuenta}")
    public List<GrupoResponse> grupos(@PathVariable String cuenta) {
        if (!CUENTA.matcher(cuenta).matches()) {
            throw ErrorApi.solicitudInvalida(List.of(new ErrorCampo("cuenta", "VALOR_INVALIDO")));
        }
        return listarGrupos.ejecutar(cuenta).stream().map(GrupoResponse::de).toList();
    }

    private static Rut rut(String valor, String campo, List<ErrorCampo> errores) {
        try {
            return new Rut(valor);
        } catch (RutInvalidoException e) {
            errores.add(new ErrorCampo(campo, "VALOR_INVALIDO"));
            return null;
        }
    }

    /** Las cuentas no se registran completas (CLAUDE.md): ****3344. */
    static String enmascarar(String cuenta) {
        return cuenta.length() <= 4 ? "****" : "****" + cuenta.substring(cuenta.length() - 4);
    }
}
