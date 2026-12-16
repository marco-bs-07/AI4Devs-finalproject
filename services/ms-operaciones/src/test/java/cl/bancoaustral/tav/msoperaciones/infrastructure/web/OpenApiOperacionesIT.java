package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;

/** El OpenAPI de springdoc documenta el contrato de POST /operaciones (regla 5 de CLAUDE.md). */
class OpenApiOperacionesIT extends BaseOperacionesIT {

    @Test
    void documentaElRequestYLosErroresDelRegistro() throws Exception {
        var cabeceras = new HttpHeaders();
        cabeceras.setBearerAuth(token(ana()));
        var r = http.exchange("/v3/api-docs", HttpMethod.GET, new HttpEntity<>(cabeceras), String.class);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        var doc = new ObjectMapper().readTree(r.getBody());
        var post = doc.at("/paths/~1operaciones/post");
        assertThat(post.at("/requestBody/content/application~1json/schema/$ref").asText())
                .endsWith("RegistroOperacionRequest");
        assertThat(post.path("responses").fieldNames()).toIterable()
                .contains("201", "400", "401", "403", "422", "503");
        assertThat(doc.at("/components/schemas/RegistroOperacionRequest/required").toString())
                .contains("cuentaCargo", "monto", "fechaCurse");
        assertThat(post.path("parameters").toString()).doesNotContain("ContextoUsuario", "usuarioId");
    }

    @Test
    void documentaLaFirmaYLaBandejaDeHu04() throws Exception {
        var cabeceras = new HttpHeaders();
        cabeceras.setBearerAuth(token(bruno()));
        var r = http.exchange("/v3/api-docs", HttpMethod.GET, new HttpEntity<>(cabeceras), String.class);

        var doc = new ObjectMapper().readTree(r.getBody());
        var firma = doc.at("/paths/~1operaciones~1firmas/post");
        assertThat(firma.at("/requestBody/content/application~1json/schema/$ref").asText())
                .endsWith("LoteFirmaInternoRequest");
        assertThat(firma.path("responses").fieldNames()).toIterable().contains("200", "400", "401", "403");
        assertThat(firma.at("/responses/200/content/*~1*/schema/$ref").asText()).endsWith("LoteFirmaResponse");
        assertThat(doc.at("/paths/~1operaciones~1bandeja-firma/get/responses").fieldNames()).toIterable()
                .contains("200", "401", "403");
        assertThat(firma.path("parameters").toString()).doesNotContain("ContextoUsuario");
    }

    @Test
    void documentaLaAnulacionDeHu07() throws Exception {
        var cabeceras = new HttpHeaders();
        cabeceras.setBearerAuth(token(ana()));
        var r = http.exchange("/v3/api-docs", HttpMethod.GET, new HttpEntity<>(cabeceras), String.class);

        var doc = new ObjectMapper().readTree(r.getBody());
        var anulacion = doc.at("/paths/~1operaciones~1{id}~1anulacion/post");
        assertThat(anulacion.isMissingNode()).as("ruta documentada").isFalse();
        assertThat(anulacion.path("responses").fieldNames()).toIterable()
                .contains("200", "401", "403", "404", "409", "503");
        assertThat(anulacion.at("/responses/200/content/*~1*/schema/$ref").asText()).endsWith("OperacionResponse");
        assertThat(anulacion.has("requestBody")).isFalse();
        assertThat(anulacion.path("parameters").toString()).doesNotContain("ContextoUsuario");
    }
}
