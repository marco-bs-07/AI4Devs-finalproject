package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.application.AnularOperacionUseCase;
import cl.bancoaustral.tav.msoperaciones.application.OperacionNoEncontradaException;
import cl.bancoaustral.tav.msoperaciones.application.SolicitanteAnulacion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.time.Clock;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Anulación de una operación (HU-07, readme §2.2 y §4). Vuelve a validar ANULAR (RN-07) antes de mirar el id. No
 * lleva cuerpo: si llega uno, se ignora.
 */
@RestController
public class AnulacionController {

    private final AnularOperacionUseCase anular;
    private final Clock reloj;

    public AnulacionController(AnularOperacionUseCase anular, Clock reloj) {
        this.anular = anular;
        this.reloj = reloj;
    }

    @Operation(summary = "Anula una operación REGISTRADA, FIRMA_PARCIAL o FIRMADA sin cargo y con fecha de curse "
            + "desde hoy (HU-07, RN-20). Sin corte horario")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Operación ANULADA",
                content = @Content(schema = @Schema(implementation = OperacionResponse.class))),
        @ApiResponse(responseCode = "401", description = "TOKEN_INTERNO_INVALIDO",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "403", description = "SIN_FUNCIONALIDAD (sin ANULAR) o ACCESO_DENEGADO "
                + "(sin empresa activa)", content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "404", description = "OPERACION_NO_ENCONTRADA: no existe, es de otra empresa o "
                + "el id no es un UUID", content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "409", description = "ESTADO_INVALIDO: el estado, el cargo o la fecha de curse "
                + "no admiten la anulación (el motivo va en detail)",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "503", description = "SERVICIO_NO_DISPONIBLE",
                content = @Content(mediaType = "application/problem+json"))})
    @PostMapping("/operaciones/{id}/anulacion")
    public OperacionResponse anular(@Parameter(hidden = true) ContextoUsuario contexto, @PathVariable String id) {
        SolicitanteAnulacion solicitante = solicitante(contexto);
        anular.autorizar(solicitante);
        return OperacionResponse.de(anular.anular(solicitante, uuid(id)), reloj.getZone());
    }

    /** Igual que en la consulta (HU-06): un id que no es un UUID canónico es una operación que no existe. */
    private static UUID uuid(String texto) {
        try {
            UUID id = UUID.fromString(texto);
            if (id.toString().equalsIgnoreCase(texto)) {
                return id;
            }
        } catch (IllegalArgumentException e) {
            // cae al 404 de abajo
        }
        throw new OperacionNoEncontradaException();
    }

    private static SolicitanteAnulacion solicitante(ContextoUsuario contexto) {
        if (!contexto.tieneEmpresaActiva()) {
            throw ErrorApi.accesoDenegado("Se requiere una empresa activa");
        }
        return new SolicitanteAnulacion(contexto.usuarioId(), contexto.empresaId(), contexto.funcionalidades());
    }
}
