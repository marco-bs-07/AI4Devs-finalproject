package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.application.LoteInvalidoException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * {@code {operacionIds: [uuid]}} de la firma y la liberación: cualquier otra forma es un lote inválido. Tamaño y
 * repetidos los valida el caso de uso. Se interpreta después de autorizar, por eso el cuerpo llega como texto.
 */
final class LecturaLote {

    private LecturaLote() {
    }

    static List<UUID> operacionIds(ObjectMapper json, String cuerpo) {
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
