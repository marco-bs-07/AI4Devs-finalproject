package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.application.RegistrarOperacionUseCase;
import cl.bancoaustral.tav.msoperaciones.application.Solicitante;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operaciones (readme §2.2 y §4). HU-03: solo el registro. No hay PUT, PATCH ni DELETE (RN-22): Spring responde 405.
 *
 * <p>El cuerpo se lee como texto y se interpreta después de autorizar: un usuario sin REGISTRAR recibe 403 aunque el
 * JSON esté mal formado, y los tipos JSON incorrectos se informan por campo.
 */
@RestController
public class OperacionesController {

    private final RegistrarOperacionUseCase registrar;
    private final ObjectMapper json;
    private final Clock reloj;

    public OperacionesController(RegistrarOperacionUseCase registrar, ObjectMapper json, Clock reloj) {
        this.registrar = registrar;
        this.json = json;
        this.reloj = reloj;
    }

    @Operation(summary = "Registra una transferencia de alto valor (HU-03): queda REGISTRADA y SIN_CARGO")
    @PostMapping(path = "/operaciones", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OperacionResponse registrar(ContextoUsuario contexto, @RequestBody(required = false) String cuerpo) {
        Solicitante solicitante = solicitante(contexto);
        registrar.autorizar(solicitante);
        var operacion = registrar.ejecutar(solicitante, LectorSolicitudRegistro.leer(objeto(cuerpo)));
        return OperacionResponse.de(operacion, reloj.getZone());
    }

    /** La empresa activa (id y RUT) es obligatoria: sin ella no hay a quién asignar la operación → 403. */
    private static Solicitante solicitante(ContextoUsuario contexto) {
        if (!contexto.tieneEmpresaActiva() || !Rut.esValido(contexto.empresaRut())) {
            throw ErrorApi.accesoDenegado("Se requiere una empresa activa");
        }
        return new Solicitante(contexto.usuarioId(), contexto.empresaId(), new Rut(contexto.empresaRut()),
                contexto.funcionalidades());
    }

    private JsonNode objeto(String cuerpo) {
        try {
            JsonNode nodo = cuerpo == null ? null : json.readTree(cuerpo);
            if (nodo != null && nodo.isObject()) {
                return nodo;
            }
        } catch (JsonProcessingException e) {
            // cae al rechazo de abajo
        }
        throw new ErrorApi(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA", "Solicitud inválida",
                "La solicitud está mal formada");
    }
}
