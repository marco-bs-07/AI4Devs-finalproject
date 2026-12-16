package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.application.ConsultarOperacionesUseCase;
import cl.bancoaustral.tav.msoperaciones.application.OperacionNoEncontradaException;
import cl.bancoaustral.tav.msoperaciones.application.SolicitanteConsulta;
import cl.bancoaustral.tav.msoperaciones.domain.FiltroConsulta;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.time.Clock;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Consulta de operaciones (HU-06, readme §2.2 y §4): listado y detalle de la empresa activa. Vuelve a validar
 * CONSULTAR (RN-07) y no modifica nada (RN-22). Los parámetros se leen como texto para informar todos los errores
 * por campo juntos.
 */
@RestController
public class ConsultaController {

    private final ConsultarOperacionesUseCase consultar;
    private final Clock reloj;

    public ConsultaController(ConsultarOperacionesUseCase consultar, Clock reloj) {
        this.consultar = consultar;
        this.reloj = reloj;
    }

    @Operation(summary = "Lista las operaciones de la empresa activa (HU-06), por número descendente, con filtros "
            + "opcionales de estado y de fecha de curse (ambos extremos incluidos)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Página de operaciones (puede venir vacía)"),
        @ApiResponse(responseCode = "400", description = "SOLICITUD_INVALIDA: errores[] con VALOR_INVALIDO o "
                + "RANGO_INVALIDO", content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "403", description = "SIN_FUNCIONALIDAD (sin CONSULTAR) o ACCESO_DENEGADO",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "503", description = "SERVICIO_NO_DISPONIBLE",
                content = @Content(mediaType = "application/problem+json"))})
    @GetMapping("/operaciones")
    public PaginaOperacionesResponse listar(@Parameter(hidden = true) ContextoUsuario contexto,
            @Parameter(description = "REGISTRADA, FIRMA_PARCIAL, FIRMADA, LIBERADA, RECHAZADA, ANULADA o CADUCADA")
            @RequestParam(required = false) String estado,
            @Parameter(description = "Fecha de curse mínima (yyyy-MM-dd)") @RequestParam(required = false) String desde,
            @Parameter(description = "Fecha de curse máxima (yyyy-MM-dd); rango máximo de 366 días")
            @RequestParam(required = false) String hasta,
            @Parameter(description = "Desde 0") @RequestParam(required = false) String pagina,
            @Parameter(description = "1 a 50; por defecto 20") @RequestParam(required = false) String tamano) {
        SolicitanteConsulta solicitante = solicitante(contexto);
        consultar.autorizar(solicitante);
        var filtro = FiltroConsulta.leer(estado, desde, hasta, pagina, tamano);
        return PaginaOperacionesResponse.de(consultar.listar(solicitante, filtro));
    }

    @Operation(summary = "Detalle de una operación de la empresa activa (HU-06): datos, firmas e historial")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Detalle"),
        @ApiResponse(responseCode = "403", description = "SIN_FUNCIONALIDAD o ACCESO_DENEGADO",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "404", description = "OPERACION_NO_ENCONTRADA: no existe, es de otra empresa o "
                + "el id no es un UUID", content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "503", description = "SERVICIO_NO_DISPONIBLE",
                content = @Content(mediaType = "application/problem+json"))})
    @GetMapping("/operaciones/{id}")
    public OperacionDetalleResponse detalle(@Parameter(hidden = true) ContextoUsuario contexto,
            @PathVariable String id) {
        SolicitanteConsulta solicitante = solicitante(contexto);
        consultar.autorizar(solicitante);
        return OperacionDetalleResponse.de(consultar.detalle(solicitante, uuid(id)), reloj.getZone());
    }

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

    private static SolicitanteConsulta solicitante(ContextoUsuario contexto) {
        if (!contexto.tieneEmpresaActiva()) {
            throw ErrorApi.accesoDenegado("Se requiere una empresa activa");
        }
        return new SolicitanteConsulta(contexto.usuarioId(), contexto.empresaId(), contexto.funcionalidades());
    }
}
