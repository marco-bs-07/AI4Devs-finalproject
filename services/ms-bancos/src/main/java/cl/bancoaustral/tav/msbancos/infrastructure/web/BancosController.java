package cl.bancoaustral.tav.msbancos.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.errores.ErrorCampo;
import cl.bancoaustral.tav.msbancos.application.ConsultarBancoUseCase;
import cl.bancoaustral.tav.msbancos.application.ListarBancosUseCase;
import cl.bancoaustral.tav.msbancos.domain.BancoNoEncontradoException;
import cl.bancoaustral.tav.msbancos.domain.Servicio;
import io.swagger.v3.oas.annotations.Operation;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints internos de ms-bancos (readme §2.2). Exigen JWT interno de usuario. */
@RestController
public class BancosController {

    private static final Pattern CODIGO = Pattern.compile("^[0-9]{3}$");

    private final ListarBancosUseCase listarBancos;
    private final ConsultarBancoUseCase consultarBanco;

    public BancosController(ListarBancosUseCase listarBancos, ConsultarBancoUseCase consultarBanco) {
        this.listarBancos = listarBancos;
        this.consultarBanco = consultarBanco;
    }

    @Operation(summary = "Bancos vigentes y habilitados en un servicio (LBTR o TEF), ordenados por nombre")
    @GetMapping("/bancos")
    public List<BancoResponse> bancos(@RequestParam(required = false) String servicio) {
        if (servicio == null || servicio.isEmpty()) {
            throw ErrorApi.solicitudInvalida(List.of(new ErrorCampo("servicio", "OBLIGATORIO")));
        }
        // Comparación exacta: el conversor de enums de Spring haría trim() y aceptaría " LBTR " (spec HU-11)
        Servicio valor = Arrays.stream(Servicio.values()).filter(s -> s.name().equals(servicio)).findFirst()
                .orElseThrow(() -> ErrorApi.solicitudInvalida(List.of(new ErrorCampo("servicio", "VALOR_INVALIDO"))));
        return listarBancos.ejecutar(valor).stream().map(BancoResponse::de).toList();
    }

    @Operation(summary = "Detalle de un banco y su habilitación por servicio (aunque no esté vigente)")
    @GetMapping("/bancos/{codigo}")
    public BancoResponse banco(@PathVariable String codigo) {
        if (!CODIGO.matcher(codigo).matches()) {
            throw ErrorApi.solicitudInvalida(List.of(new ErrorCampo("codigo", "VALOR_INVALIDO")));
        }
        try {
            return BancoResponse.de(consultarBanco.ejecutar(codigo));
        } catch (BancoNoEncontradoException e) {
            throw new ErrorApi(HttpStatus.NOT_FOUND, "BANCO_NO_ENCONTRADO", "Banco no encontrado", e.getMessage());
        }
    }
}
