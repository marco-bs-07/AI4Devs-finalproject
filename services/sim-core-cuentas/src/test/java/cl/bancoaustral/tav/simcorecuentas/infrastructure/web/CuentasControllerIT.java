package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.simcorecuentas.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;

/** T6 y T6b de la spec HU-12a: GET /cuentas contra PostgreSQL con V2 y la semilla. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CuentasControllerIT extends BasePostgresIT {

    JsonNode cuentas(String rut) {
        return get("/cuentas?rutTitular=" + rut, tokenDeUsuario(), JsonNode.class).getBody();
    }

    static List<String> numeros(JsonNode lista) {
        List<String> numeros = new ArrayList<>();
        lista.forEach(c -> numeros.add(c.get("numero").asText()));
        return numeros;
    }

    @Test
    void losRoblesTieneSusCuatroCuentasOrdenadasConSaldoYEstado() {
        JsonNode r = cuentas("76123456-0");

        assertThat(numeros(r)).containsExactly("0011223344", "0011223345", "0011223346", "0011223347");
        assertThat(r.get(0).get("moneda").asText()).isEqualTo("CLP");
        assertThat(r.get(0).get("saldo").asLong()).isEqualTo(2_000_000_000L);
        assertThat(r.get(1).get("saldo").asLong()).isEqualTo(1_000_000L);
        assertThat(r.get(2).get("estado").asText()).isEqualTo("BLOQUEADA");
        assertThat(r.get(2).get("saldo").asLong()).isEqualTo(500_000_000L);
        assertThat(r.get(3).get("estado").asText()).isEqualTo("ACTIVA");
        assertThat(r.get(3).get("saldo").asLong()).isEqualTo(500_000_000L);
        assertThat(r.get(0).has("simularTimeout")).isFalse();
    }

    @Test
    void comercialPacificoTieneUnaCuenta() {
        JsonNode r = cuentas("77654321-7");

        assertThat(numeros(r)).containsExactly("0022334455");
        assertThat(r.get(0).get("saldo").asLong()).isEqualTo(300_000_000L);
    }

    @Test
    void titularSinCuentasDevuelveListaVacia() {
        assertThat(cuentas("11111111-1")).isEmpty();
    }

    @Test
    void laSemillaSimulaTimeoutSoloEnLaCuentaTerminadaEn47() {
        assertThat(jdbc.queryForList("select numero from cuenta where simular_timeout", String.class))
                .containsExactly("0011223347");
        assertThat(jdbc.queryForObject("select count(*) from cuenta", Integer.class)).isEqualTo(5);
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "/cuentas,                          OBLIGATORIO",
            "/cuentas?rutTitular=,              OBLIGATORIO",
            "/cuentas?rutTitular=76.123.456-0,  VALOR_INVALIDO",
            "/cuentas?rutTitular=761234560,     VALOR_INVALIDO",
            "/cuentas?rutTitular=76123456-1,    VALOR_INVALIDO",
            "/cuentas?rutTitular=76123456-0&rutTitular=77654321-7, VALOR_INVALIDO",
    })
    void rutTitularInvalidoEs400ConSuCampo(String ruta, String codigo) {
        var r = get(ruta, tokenDeUsuario(), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        assertThat(r.getBody().get("errores").get(0).get("campo").asText()).isEqualTo("rutTitular");
        assertThat(r.getBody().get("errores").get(0).get("codigo").asText()).isEqualTo(codigo);
    }
}
