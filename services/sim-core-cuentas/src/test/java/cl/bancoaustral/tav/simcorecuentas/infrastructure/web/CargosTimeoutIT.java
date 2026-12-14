package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.simcorecuentas.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/**
 * T9 de la spec HU-12a: la cuenta 0011223347 no responde antes del timeout del cliente y no aplica el cargo.
 * Usa tiempo real acotado (300 ms) porque lo que se prueba es justamente el timeout; no hay sleep en el test.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "tav.core.retardo-timeout=300ms")
class CargosTimeoutIT extends BasePostgresIT {

    @LocalServerPort int puerto;

    RestClient cliente(Duration lectura) {
        var fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setReadTimeout(lectura);
        return RestClient.builder().baseUrl("http://localhost:" + puerto).requestFactory(fabrica).build();
    }

    @Test
    void elClienteVenceSuTimeoutYElCargoNoSeAplica() {
        UUID x = UUID.randomUUID();
        String cuerpo = cargo(x, "0011223347", 1_000);

        assertThatThrownBy(() -> cliente(Duration.ofMillis(100)).post().uri("/cargos")
                .contentType(MediaType.APPLICATION_JSON).headers(h -> h.setBearerAuth(tokenDeUsuario()))
                .body(cuerpo).retrieve().toBodilessEntity())
                .isInstanceOf(ResourceAccessException.class)
                .hasRootCauseInstanceOf(SocketTimeoutException.class);

        // Una segunda llamada sin apuro ve la respuesta final del simulador: 504 y sin cargo
        var r = post("/cargos", cuerpo, tokenDeUsuario(), JsonNode.class);
        assertThat(r.getStatusCode().value()).isEqualTo(504);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("TIEMPO_EXCEDIDO");
        assertThat(saldo("0011223347")).isEqualTo(500_000_000L);
        assertThat(movimientos(x)).isZero();
    }

    @Test
    void laReversaSobreLaCuentaDeTimeoutRespondeDeInmediato() {
        JsonNode r = cliente(Duration.ofMillis(250)).post().uri("/cargos/{id}/reversa", UUID.randomUUID())
                .headers(h -> h.setBearerAuth(tokenDeUsuario())).retrieve().body(JsonNode.class);

        assertThat(r.get("resultado").asText()).isEqualTo("NO_APLICA");
    }

    @Test
    void lasValidacionesYLaCuentaInexistenteNoEsperan() {
        var cliente = cliente(Duration.ofMillis(250));

        var invalida = cliente.post().uri("/cargos").contentType(MediaType.APPLICATION_JSON)
                .headers(h -> h.setBearerAuth(tokenDeUsuario())).body(cargo(UUID.randomUUID(), "0011223347", 0))
                .exchange((req, res) -> res.getStatusCode().value());
        assertThat(invalida).isEqualTo(400);

        var inexistente = cliente.post().uri("/cargos").contentType(MediaType.APPLICATION_JSON)
                .headers(h -> h.setBearerAuth(tokenDeUsuario())).body(cargo(UUID.randomUUID(), "9999999999", 1))
                .exchange((req, res) -> res.getStatusCode().value());
        assertThat(inexistente).isEqualTo(404);
    }

    @Test
    void laRepeticionInconsistenteYLaOperacionReversadaSobreLaCuentaDeTimeoutNoEsperan() {
        var cliente = cliente(Duration.ofMillis(250));
        UUID x = UUID.randomUUID();
        post("/cargos", cargo(x, "0011223344", 100), tokenDeUsuario(), JsonNode.class);
        UUID y = UUID.randomUUID();
        post("/cargos/" + y + "/reversa", null, tokenDeUsuario(), JsonNode.class);

        for (UUID id : new UUID[] {x, y}) {
            var status = cliente.post().uri("/cargos").contentType(MediaType.APPLICATION_JSON)
                    .headers(h -> h.setBearerAuth(tokenDeUsuario())).body(cargo(id, "0011223347", 100))
                    .exchange((req, res) -> res.getStatusCode().value());
            assertThat(status).isEqualTo(409);
        }
    }
}
