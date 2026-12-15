package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msusuarios.application.CodigoActualUseCase;
import cl.bancoaustral.tav.msusuarios.domain.TipoUsuario;
import cl.bancoaustral.tav.msusuarios.domain.TotpNoConfiguradoException;
import io.swagger.v3.oas.annotations.Operation;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Token virtual de la demo (HU-10): el código vigente del propio apoderado. Solo existe con el perfil demo; sin él,
 * la ruta responde 404 RECURSO_NO_ENCONTRADO. Un banco real nunca expondría el código desde el servidor.
 */
@RestController
@RequestMapping("/usuarios")
@Profile("demo")
public class TokenVirtualController {

    private final CodigoActualUseCase codigoActual;

    public TokenVirtualController(CodigoActualUseCase codigoActual) {
        this.codigoActual = codigoActual;
    }

    @Operation(summary = "Código TOTP vigente del propio usuario (solo perfil demo)")
    @GetMapping("/{id}/totp/actual")
    public CodigoTotpResponse actual(@PathVariable UUID id, ContextoUsuario contexto) {
        if (!contexto.usuarioId().equals(id)) {
            throw ErrorApi.accesoDenegado("Solo puede ver su propio token");
        }
        if (!TipoUsuario.APODERADO.name().equals(contexto.tipo())) {
            throw ErrorApi.accesoDenegado("El token virtual es solo para apoderados en la empresa activa");
        }
        try {
            var codigo = codigoActual.ejecutar(id);
            return new CodigoTotpResponse(codigo.codigo(), codigo.segundosRestantes());
        } catch (TotpNoConfiguradoException e) {
            throw new ErrorApi(HttpStatus.CONFLICT, "TOTP_NO_CONFIGURADO", "Token virtual no configurado",
                    "El usuario no tiene token virtual configurado");
        }
    }
}
