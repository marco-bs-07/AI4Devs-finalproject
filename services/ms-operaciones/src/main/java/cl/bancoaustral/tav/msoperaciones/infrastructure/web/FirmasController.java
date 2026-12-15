package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.comun.errores.ErrorApi;
import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.application.BandejaFirmaUseCase;
import cl.bancoaustral.tav.msoperaciones.application.FirmarLoteUseCase;
import cl.bancoaustral.tav.msoperaciones.application.LoteInvalidoException;
import cl.bancoaustral.tav.msoperaciones.application.SolicitanteFirma;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Firma de operaciones (HU-04, readme §2.2 y §4). El TOTP lo valida el BFF antes de llamar aquí; este servicio
 * vuelve a validar la autorización (FIRMAR y APODERADO) y el lote.
 *
 * <p>Como en el registro, el cuerpo se lee como texto y se interpreta después de autorizar: sin FIRMAR → 403 aunque
 * el JSON esté mal formado.
 */
@RestController
public class FirmasController {

    /** Documentación del request (el cuerpo se lee como texto). */
    @Schema(name = "LoteFirmaInternoRequest")
    record LoteFirmaRequestDoc(
            @Schema(description = "1 a 10 operaciones, sin repetidas", minLength = 1) List<UUID> operacionIds) {}

    private final FirmarLoteUseCase firmar;
    private final BandejaFirmaUseCase bandeja;
    private final ObjectMapper json;

    public FirmasController(FirmarLoteUseCase firmar, BandejaFirmaUseCase bandeja, ObjectMapper json) {
        this.firmar = firmar;
        this.bandeja = bandeja;
        this.json = json;
    }

    @Operation(summary = "Firma un lote de 1 a 10 operaciones (HU-04): cada una se evalúa por separado",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = "application/json",
                            schema = @Schema(implementation = LoteFirmaRequestDoc.class))))
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Lote procesado: revisar el resultado por operación",
                content = @Content(schema = @Schema(implementation = LoteFirmaResponse.class))),
        @ApiResponse(responseCode = "400", description = "LOTE_INVALIDO (vacío, más de 10, repetidas o mal formado)",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "401", description = "TOKEN_INTERNO_INVALIDO",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "403", description = "SIN_FUNCIONALIDAD (sin FIRMAR o no APODERADO) o "
                + "ACCESO_DENEGADO (sin empresa activa o RUT de usuario inválido)", content = @Content(mediaType = "application/problem+json"))})
    @PostMapping(path = "/operaciones/firmas", consumes = MediaType.APPLICATION_JSON_VALUE)
    public LoteFirmaResponse firmar(@Parameter(hidden = true) ContextoUsuario contexto,
            @RequestBody(required = false) String cuerpo) {
        SolicitanteFirma solicitante = solicitante(contexto);
        firmar.autorizar(solicitante);
        return LoteFirmaResponse.de(firmar.ejecutar(solicitante, operacionIds(cuerpo)));
    }

    @Operation(summary = "Bandeja de firma (HU-04): REGISTRADA y FIRMA_PARCIAL de la empresa activa, firmables "
            + "ahora y sin firma del usuario, por fecha de curse y número")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Operaciones por firmar (puede ser vacía)"),
        @ApiResponse(responseCode = "401", description = "TOKEN_INTERNO_INVALIDO",
                content = @Content(mediaType = "application/problem+json")),
        @ApiResponse(responseCode = "403", description = "SIN_FUNCIONALIDAD o ACCESO_DENEGADO",
                content = @Content(mediaType = "application/problem+json"))})
    @GetMapping("/operaciones/bandeja-firma")
    public List<OperacionBandejaResponse> bandeja(@Parameter(hidden = true) ContextoUsuario contexto) {
        return bandeja.ejecutar(solicitante(contexto)).stream().map(OperacionBandejaResponse::de).toList();
    }

    /** Empresa activa obligatoria (sin ella no hay a qué empresa acotar la firma) y RUT del firmante válido. */
    private static SolicitanteFirma solicitante(ContextoUsuario contexto) {
        if (!contexto.tieneEmpresaActiva()) {
            throw ErrorApi.accesoDenegado("Se requiere una empresa activa");
        }
        if (!Rut.esValido(contexto.rut())) {
            throw ErrorApi.accesoDenegado("El RUT del usuario no es válido");
        }
        return new SolicitanteFirma(contexto.usuarioId(), new Rut(contexto.rut()), contexto.empresaId(),
                contexto.tipo(), contexto.funcionalidades());
    }

    /** {operacionIds: [uuid]}: cualquier otra forma es un lote inválido. Tamaño y repetidos los valida el caso de uso. */
    private List<UUID> operacionIds(String cuerpo) {
        JsonNode nodo;
        try {
            nodo = cuerpo == null ? null : json.readTree(cuerpo);
        } catch (JsonProcessingException e) {
            nodo = null;
        }
        JsonNode ids = nodo == null || !nodo.isObject() ? null : nodo.get("operacionIds");
        if (ids == null || !ids.isArray()) {
            throw new LoteInvalidoException("operacionIds es obligatorio y debe ser una lista");
        }
        List<UUID> resultado = new ArrayList<>();
        for (JsonNode id : ids) {
            if (!id.isTextual()) {
                throw new LoteInvalidoException("operacionIds solo admite identificadores");
            }
            try {
                resultado.add(UUID.fromString(id.asText()));
            } catch (IllegalArgumentException e) {
                throw new LoteInvalidoException("operacionIds solo admite identificadores");
            }
        }
        return resultado;
    }
}
