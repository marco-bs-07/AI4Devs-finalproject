package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.application.BandejaLiberacionUseCase;
import cl.bancoaustral.tav.msoperaciones.application.LiberarLoteUseCase;
import cl.bancoaustral.tav.msoperaciones.application.SolicitanteLiberacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Liberación de operaciones (HU-05, readme §2.2 y §4). Sin TOTP (RN-15). Este servicio vuelve a validar la
 * autorización (LIBERAR, delegado o apoderado) y el lote; el cuerpo se interpreta después de autorizar.
 */
@RestController
public class LiberacionesController {

    @Schema(name = "LoteLiberacionInternoRequest")
    record LoteLiberacionRequestDoc(
            @Schema(description = "1 a 10 operaciones, sin repetidas", minLength = 1) List<UUID> operacionIds) {}

    private final LiberarLoteUseCase liberar;
    private final BandejaLiberacionUseCase bandeja;
    private final ObjectMapper json;

    public LiberacionesController(LiberarLoteUseCase liberar, BandejaLiberacionUseCase bandeja, ObjectMapper json) {
        this.liberar = liberar;
        this.bandeja = bandeja;
        this.json = json;
    }

    @Operation(summary = "Libera un lote de 1 a 10 operaciones FIRMADAS (HU-05): cada una se procesa por separado",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = LoteLiberacionRequestDoc.class))))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Lote procesado: revisar el resultado por operación",
                content = @Content(schema = @Schema(implementation = LoteLiberacionResponse.class))),
        @ApiResponse(responseCode = "400", description = "LOTE_INVALIDO (vacío, más de 10, repetidas o mal formado)",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "401", description = "TOKEN_INTERNO_INVALIDO",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "403", description = "SIN_FUNCIONALIDAD (sin LIBERAR) o ACCESO_DENEGADO "
                + "(sin empresa activa)", content = @Content(mediaType = "application/problem+json"))})
    @PostMapping(path = "/operaciones/liberaciones", consumes = MediaType.APPLICATION_JSON_VALUE)
    public LoteLiberacionResponse liberar(@Parameter(hidden = true) ContextoUsuario contexto,
            @RequestBody(required = false) String cuerpo) {
        SolicitanteLiberacion solicitante = solicitante(contexto);
        liberar.autorizar(solicitante);
        return LoteLiberacionResponse.de(liberar.ejecutar(solicitante, LecturaLote.operacionIds(json, cuerpo)));
    }

    @Operation(summary = "Bandeja de liberación (HU-05): FIRMADAS no vencidas de la empresa activa, saldos de sus "
            + "cuentas y aviso de corte de las 16:00")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Bandeja (las operaciones pueden ser una lista vacía)"),
        @ApiResponse(responseCode = "403", description = "SIN_FUNCIONALIDAD o ACCESO_DENEGADO",
                content = @Content(mediaType = "application/problem+json"))})
    @GetMapping("/operaciones/bandeja-liberacion")
    public BandejaLiberacionResponse bandeja(@Parameter(hidden = true) ContextoUsuario contexto) {
        return BandejaLiberacionResponse.de(bandeja.ejecutar(solicitante(contexto)));
    }

    /** Empresa activa obligatoria: acota la liberación y da el RUT para consultar los saldos. */
    private static SolicitanteLiberacion solicitante(ContextoUsuario contexto) {
        if (!contexto.tieneEmpresaActiva() || !Rut.esValido(contexto.empresaRut())) {
            throw ErrorApi.accesoDenegado("Se requiere una empresa activa");
        }
        return new SolicitanteLiberacion(contexto.usuarioId(), contexto.empresaId(), new Rut(contexto.empresaRut()),
                contexto.funcionalidades());
    }
}
