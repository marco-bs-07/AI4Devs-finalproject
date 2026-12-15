package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;

/**
 * L6 reducido (spec HU-05, T1 y decisión 1): con la configuración real de los beans, el plazo del lote se mide con el
 * tiempo del sistema y no con el reloj de negocio, que en los IT está fijo y nunca lo agotaría. Plazo de 2 s (el real
 * es 8 s) y un core que no responde dentro del read timeout de los IT (1 s): el lote se corta después de pocas
 * operaciones y las restantes siguen FIRMADAS sin llamar al core.
 */
@TestPropertySource(properties = "tav.liberacion.presupuesto=2s")
class LiberacionPresupuestoIT extends BaseOperacionesIT {

    @Autowired ObjectMapper json;

    @Test
    void conElCoreLentoElLoteSeCortaAlAgotarElPlazoYLasRestantesNoSeIntentan() throws Exception {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            ids.add(firmada("0011223347", 25_000_000L, HOY));
        }
        cargo("0011223347", okJson("{\"resultado\":\"OK\"}").withFixedDelay(1_500));
        reversa(okJson("{\"resultado\":\"NO_APLICA\"}"));

        var respuesta = liberarLote(token(ana()), ids.toArray(UUID[]::new));

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode resultados = json.readTree(respuesta.getBody()).get("resultados");
        int intentadas = llamadasACargos();
        // Cada operación tarda al menos 1 s (read timeout): con 2 s de plazo se intentan 2 o 3, nunca las 10
        assertThat(intentadas).isBetween(1, 4);
        for (int i = 0; i < 10; i++) {
            JsonNode r = resultados.get(i);
            if (i < intentadas) {
                assertThat(r.get("codigoError").asText()).isEqualTo("TIMEOUT_CORE");
            } else {
                assertThat(r.get("codigoError").asText()).as("operación %d", i).isEqualTo("SERVICIO_NO_DISPONIBLE");
                assertThat(jdbc.queryForMap("select estado, estado_cargo, version from operacion where id = ?",
                        ids.get(i))).containsEntry("estado", "FIRMADA").containsEntry("estado_cargo", "SIN_CARGO")
                        .containsEntry("version", 1);
            }
        }
    }
}
