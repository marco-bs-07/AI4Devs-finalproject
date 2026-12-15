package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msusuarios.application.ValidarTotpUseCase;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Validación del TOTP (RN-15). La usará el BFF al firmar (HU-04). Nunca registra el código. */
@RestController
@RequestMapping("/usuarios")
public class TotpController {

    private static final Logger LOG = LoggerFactory.getLogger(TotpController.class);

    private final ValidarTotpUseCase validar;

    public TotpController(ValidarTotpUseCase validar) {
        this.validar = validar;
    }

    @Operation(summary = "Valida y consume un código TOTP del propio usuario (ventana ±1, antirreplay)")
    @PostMapping("/{id}/totp/validar")
    public ValidarTotpResponse validar(@PathVariable UUID id, @Valid @RequestBody ValidarTotpRequest solicitud,
            ContextoUsuario contexto) {
        if (!contexto.usuarioId().equals(id)) {
            throw ErrorApi.accesoDenegado("Solo puede validar su propio token");
        }
        boolean valido = validar.ejecutar(id, solicitud.codigo());
        LOG.info("Validación TOTP usuarioId={} valido={}", id, valido);
        return new ValidarTotpResponse(valido);
    }
}
