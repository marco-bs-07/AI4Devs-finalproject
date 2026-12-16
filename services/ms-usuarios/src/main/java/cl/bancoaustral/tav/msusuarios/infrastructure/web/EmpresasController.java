package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msusuarios.application.UsuariosDeEmpresaUseCase;
import cl.bancoaustral.tav.msusuarios.domain.AccesoDenegadoException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Usuarios de una empresa (HU-06, readme §2.2). Expone el RUT y el nombre de los colegas, así que exige un token de
 * usuario cuya empresa activa sea la del path y que tenga CONSULTAR (también lo valida el BFF). El token de servicio
 * no sirve: esta ruta no está en la lista del token de servicio (ADR-0003).
 */
@RestController
@RequestMapping("/empresas")
public class EmpresasController {

    private final UsuariosDeEmpresaUseCase usuariosDeEmpresa;

    public EmpresasController(UsuariosDeEmpresaUseCase usuariosDeEmpresa) {
        this.usuariosDeEmpresa = usuariosDeEmpresa;
    }

    @Operation(summary = "Usuarios vinculados a la empresa activa (también los inactivos), con id, RUT y nombre")
    @GetMapping("/{empresaId}/usuarios")
    public List<UsuarioEmpresaResponse> usuarios(@PathVariable UUID empresaId,
            @Parameter(hidden = true) ContextoUsuario contexto) {
        try {
            return usuariosDeEmpresa.ejecutar(empresaId, contexto.empresaId(), contexto.funcionalidades()).stream()
                    .map(u -> new UsuarioEmpresaResponse(u.id(), u.rut(), u.nombre()))
                    .toList();
        } catch (AccesoDenegadoException e) {
            throw ErrorApi.accesoDenegado(e.getMessage());
        }
    }
}
