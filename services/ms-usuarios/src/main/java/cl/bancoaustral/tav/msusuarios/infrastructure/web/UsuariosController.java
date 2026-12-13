package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.errores.ErrorCampo;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msusuarios.application.AutenticarUseCase;
import cl.bancoaustral.tav.msusuarios.application.ListarEmpresasUseCase;
import cl.bancoaustral.tav.msusuarios.domain.CredencialesInvalidasException;
import cl.bancoaustral.tav.msusuarios.domain.Rut;
import cl.bancoaustral.tav.msusuarios.domain.RutInvalidoException;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints internos de ms-usuarios (readme §2.2). Solo los invoca el BFF con JWT interno. */
@RestController
@RequestMapping("/usuarios")
public class UsuariosController {

    private static final Logger LOG = LoggerFactory.getLogger(UsuariosController.class);

    /** bcrypt solo considera los primeros 72 bytes; más allá se rechaza explícitamente. */
    static final int MAX_BYTES_PASSWORD = 72;

    private final AutenticarUseCase autenticar;
    private final ListarEmpresasUseCase listarEmpresas;

    public UsuariosController(AutenticarUseCase autenticar, ListarEmpresasUseCase listarEmpresas) {
        this.autenticar = autenticar;
        this.listarEmpresas = listarEmpresas;
    }

    /** Acepta token de servicio: es el único endpoint que se llama antes de conocer al usuario. */
    @Operation(summary = "Verifica RUT y contraseña")
    @PostMapping("/autenticar")
    public UsuarioResponse autenticar(@Valid @RequestBody AutenticarRequest solicitud) {
        if (solicitud.password().getBytes(StandardCharsets.UTF_8).length > MAX_BYTES_PASSWORD) {
            throw ErrorApi.solicitudInvalida(List.of(new ErrorCampo("password", "LONGITUD_INVALIDA")));
        }
        Rut rut;
        try {
            rut = Rut.de(solicitud.rut());
        } catch (RutInvalidoException e) {
            throw ErrorApi.solicitudInvalida(List.of(new ErrorCampo("rut", "RUT_INVALIDO")));
        }
        try {
            var usuario = autenticar.ejecutar(rut, solicitud.password());
            LOG.info("Autenticación exitosa usuarioId={}", usuario.id());
            return new UsuarioResponse(usuario.id(), usuario.rut(), usuario.nombre());
        } catch (CredencialesInvalidasException e) {
            // Sin RUT ni contraseña en el log (CLAUDE.md, seguridad)
            LOG.info("Autenticación rechazada");
            throw new ErrorApi(HttpStatus.UNAUTHORIZED, "CREDENCIALES_INVALIDAS", "Credenciales inválidas",
                    "RUT o contraseña incorrectos");
        }
    }

    /** Exige token de usuario y que el {id} sea el del propio usuario (sin IDOR). */
    @Operation(summary = "Empresas activas del usuario con su tipo y funcionalidades")
    @GetMapping("/{id}/empresas")
    public List<EmpresaResponse> empresas(@PathVariable UUID id, ContextoUsuario contexto) {
        if (!contexto.usuarioId().equals(id)) {
            throw ErrorApi.accesoDenegado("Solo puede consultar sus propias empresas");
        }
        return listarEmpresas.ejecutar(id).stream()
                .map(e -> new EmpresaResponse(e.empresaId(), e.rut(), e.razonSocial(), e.tipo().name(),
                        e.funcionalidades().stream().map(Enum::name).sorted().toList()))
                .toList();
    }
}
