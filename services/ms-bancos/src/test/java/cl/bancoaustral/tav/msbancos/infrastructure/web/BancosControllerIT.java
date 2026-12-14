package cl.bancoaustral.tav.msbancos.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msbancos.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** HU-11 (TAV-BE-09) contra PostgreSQL real con V2 y la semilla (perfil local: la semilla solo carga ahí). */
@ActiveProfiles("local")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BancosControllerIT extends BasePostgresIT {

    static List<String> nombres(JsonNode lista) {
        List<String> nombres = new ArrayList<>();
        lista.forEach(b -> nombres.add(b.get("nombre").asText()));
        return nombres;
    }

    JsonNode bancos(String servicio) {
        return get("/bancos?servicio=" + servicio, tokenDeUsuario(), JsonNode.class).getBody();
    }

    @Test
    void lbtrDevuelveExactamenteLosQueOperanOrdenadosPorNombre() {
        assertThat(nombres(bancos("LBTR")))
                .containsExactly("Banco Austral", "Banco Cordillera", "Banco Litoral", "Banco Valle Central");
    }

    @Test
    void tefIncluyeAndinoYPatagoniaPeroNoBoreal() {
        assertThat(nombres(bancos("TEF"))).containsExactly("Banco Andino", "Banco Austral", "Banco Cordillera",
                "Banco Patagonia Norte", "Banco Valle Central");
    }

    @Test
    void cadaBancoTraeSusServiciosEnOrdenLbtrTef() {
        JsonNode austral = bancos("LBTR").get(0);

        assertThat(austral.get("codigo").asText()).isEqualTo("101");
        assertThat(austral.get("rut").asText()).isEqualTo("97101000-2");
        assertThat(austral.get("servicios").toString())
                .isEqualTo("[{\"servicio\":\"LBTR\",\"habilitado\":true},{\"servicio\":\"TEF\",\"habilitado\":true}]");
    }

    @Test
    void detalleDeAndinoMuestraLbtrDeshabilitado() {
        JsonNode andino = get("/bancos/106", tokenDeUsuario(), JsonNode.class).getBody();

        assertThat(andino.get("vigente").asBoolean()).isTrue();
        assertThat(andino.get("servicios").toString())
                .isEqualTo("[{\"servicio\":\"LBTR\",\"habilitado\":false},{\"servicio\":\"TEF\",\"habilitado\":true}]");
    }

    @Test
    void detalleDeBorealMuestraQueNoEstaVigente() {
        assertThat(get("/bancos/107", tokenDeUsuario(), JsonNode.class).getBody().get("vigente").asBoolean()).isFalse();
    }

    @Test
    void bancoInexistenteResponde404() {
        var r = get("/bancos/999", tokenDeUsuario(), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(404);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("BANCO_NO_ENCONTRADO");
    }

    @ParameterizedTest(name = "{0} → {1}/{2}")
    @CsvSource({
            "/bancos,                servicio, OBLIGATORIO",
            "/bancos?servicio=,      servicio, OBLIGATORIO",
            "/bancos?servicio=lbtr,  servicio, VALOR_INVALIDO",
            "/bancos?servicio=XYZ,   servicio, VALOR_INVALIDO",
            "/bancos?servicio=%20LBTR%20, servicio, VALOR_INVALIDO",
            "/bancos/0102,           codigo,   VALOR_INVALIDO",
            "/bancos/ABC,            codigo,   VALOR_INVALIDO",
    })
    void erroresDeParametrosConSuCampo(String ruta, String campo, String codigo) {
        var r = get(ruta, tokenDeUsuario(), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().get("errores").get(0).get("campo").asText()).isEqualTo(campo);
        assertThat(r.getBody().get("errores").get(0).get("codigo").asText()).isEqualTo(codigo);
    }

    @Test
    void losRutDeLaSemillaSonValidosYSinPuntos() {
        List<JsonNode> todos = new ArrayList<>();
        bancos("LBTR").forEach(todos::add);
        bancos("TEF").forEach(todos::add);
        for (String codigo : List.of("101", "102", "103", "104", "105", "106", "107")) {
            todos.add(get("/bancos/" + codigo, tokenDeUsuario(), JsonNode.class).getBody());
        }
        assertThat(todos).allSatisfy(b -> assertThat(rutValido(b.get("rut").asText())).as(b.toString()).isTrue());
    }

    static boolean rutValido(String rut) {
        if (!rut.matches("^[1-9][0-9]{0,8}-[0-9K]$")) {
            return false;
        }
        long n = Long.parseLong(rut.substring(0, rut.indexOf('-')));
        int suma = 0;
        int m = 2;
        for (; n > 0; n /= 10) {
            suma += (int) (n % 10) * m;
            m = m == 7 ? 2 : m + 1;
        }
        int r = 11 - suma % 11;
        String dv = r == 11 ? "0" : r == 10 ? "K" : String.valueOf(r);
        return rut.endsWith("-" + dv);
    }

    @Test
    void sinTokenResponde401YConTokenDeServicio403() {
        var sinToken = get("/bancos?servicio=LBTR", null, JsonNode.class);
        var deServicio = get("/bancos/101", jwt.firmarDeServicio(), JsonNode.class);

        assertThat(sinToken.getStatusCode().value()).isEqualTo(401);
        assertThat(sinToken.getBody().get("codigo").asText()).isEqualTo("TOKEN_INTERNO_INVALIDO");
        assertThat(deServicio.getStatusCode().value()).isEqualTo(403);
        assertThat(deServicio.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void healthNoExigeToken() {
        assertThat(get("/actuator/health", null, String.class).getStatusCode().value()).isEqualTo(200);
    }
}
