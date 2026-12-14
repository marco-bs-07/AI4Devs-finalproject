package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.simcorecuentas.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;

/** T7, T8, T10 y T11 de la spec HU-12a: cargos, consulta y reversa contra PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CargosControllerIT extends BasePostgresIT {

    JsonNode cargar(UUID id, String cuenta, Object monto) {
        var r = post("/cargos", cargo(id, cuenta, monto), tokenDeUsuario(), JsonNode.class);
        assertThat(r.getStatusCode().value()).as(r.getBody().toString()).isEqualTo(200);
        return r.getBody();
    }

    JsonNode reversar(UUID id) {
        var r = post("/cargos/" + id + "/reversa", null, tokenDeUsuario(), JsonNode.class);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        return r.getBody();
    }

    @Test
    void cargoOkDescuentaYRegistraUnMovimiento() {
        UUID x = UUID.randomUUID();

        JsonNode r = cargar(x, "0011223344", 120_000_000L);

        assertThat(r.get("idOperacion").asText()).isEqualTo(x.toString());
        assertThat(r.get("resultado").asText()).isEqualTo("OK");
        assertThat(r.get("saldoResultante").asLong()).isEqualTo(1_880_000_000L);
        assertThat(saldo("0011223344")).isEqualTo(1_880_000_000L);
        assertThat(movimientos(x)).isEqualTo(1);
    }

    @Test
    void repetirElCargoNoDescuentaDosVecesYDevuelveElSaldoOriginal() {
        UUID x = UUID.randomUUID();
        cargar(x, "0011223344", 120_000_000L);
        cargar(UUID.randomUUID(), "0011223344", 80_000_000L);

        JsonNode repetido = cargar(x, "0011223344", 120_000_000L);

        assertThat(repetido.get("resultado").asText()).isEqualTo("OK");
        assertThat(repetido.get("saldoResultante").asLong()).isEqualTo(1_880_000_000L);
        assertThat(saldo("0011223344")).isEqualTo(1_800_000_000L);
        assertThat(movimientos(x)).isEqualTo(1);
    }

    @Test
    void saldoInsuficienteYCuentaBloqueadaSon200SinMovimiento() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        JsonNode insuficiente = cargar(a, "0011223345", 10_000_000L);
        JsonNode bloqueada = cargar(b, "0011223346", 1L);

        assertThat(insuficiente.get("resultado").asText()).isEqualTo("SALDO_INSUFICIENTE");
        assertThat(insuficiente.get("saldoResultante").isNull()).isTrue();
        assertThat(bloqueada.get("resultado").asText()).isEqualTo("CUENTA_BLOQUEADA");
        assertThat(saldo("0011223345")).isEqualTo(1_000_000L);
        assertThat(saldo("0011223346")).isEqualTo(500_000_000L);
        assertThat(movimientos(a) + movimientos(b)).isZero();
    }

    @Test
    void cuentaInexistenteOSinCerosALaIzquierdaEs404() {
        for (String cuenta : new String[] {"9999999999", "11223344"}) {
            var r = post("/cargos", cargo(UUID.randomUUID(), cuenta, 1), tokenDeUsuario(), JsonNode.class);
            assertThat(r.getStatusCode().value()).isEqualTo(404);
            assertThat(r.getBody().get("codigo").asText()).isEqualTo("CUENTA_NO_ENCONTRADA");
        }
    }

    @Test
    void mismaOperacionConOtrosDatosEs409YDespuesDeLaReversaTambien() {
        UUID x = UUID.randomUUID();
        cargar(x, "0011223344", 100);

        var otroMonto = post("/cargos", cargo(x, "0011223344", 101), tokenDeUsuario(), JsonNode.class);
        assertThat(otroMonto.getStatusCode().value()).isEqualTo(409);
        assertThat(otroMonto.getBody().get("codigo").asText()).isEqualTo("CARGO_INCONSISTENTE");

        reversar(x);
        var trasReversa = post("/cargos", cargo(x, "0011223344", 100), tokenDeUsuario(), JsonNode.class);
        assertThat(trasReversa.getStatusCode().value()).isEqualTo(409);
        assertThat(trasReversa.getBody().get("codigo").asText()).isEqualTo("CARGO_REVERSADO");
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{\"idOperacion\":\"%s\",\"cuenta\":\"0011223344\",\"monto\":0}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"0011223344\",\"monto\":-5}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"0011223344\",\"monto\":1.5}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"0011223344\",\"monto\":\"100\"}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"0011223344\",\"monto\":1000000000000000}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"0011223344\",\"monto\":9223372036854775807}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"0011223344\"}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"\",\"monto\":1}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"00112233AB\",\"monto\":1}",
            "{\"idOperacion\":\"%s\",\"cuenta\":\"123456789012345678901\",\"monto\":1}",
            "{\"idOperacion\":\"%s\",\"monto\":1}",
            "{\"idOperacion\":\"no-es-uuid\",\"cuenta\":\"0011223344\",\"monto\":1}",
            "{\"cuenta\":\"0011223344\",\"monto\":1}",
    })
    void solicitudesInvalidasSon400SinTocarElSaldo(String plantilla) {
        var r = post("/cargos", plantilla.formatted(UUID.randomUUID()), tokenDeUsuario(),
                JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(jdbc.queryForObject("select count(*) from movimiento", Integer.class)).isZero();
    }

    @Test
    void consultaDelCargoPasaDeAplicadoAReversado() {
        UUID x = UUID.randomUUID();
        cargar(x, "0011223344", 100);

        JsonNode aplicado = get("/cargos/" + x, tokenDeUsuario(), JsonNode.class).getBody();
        assertThat(aplicado.get("estado").asText()).isEqualTo("APLICADO");
        assertThat(aplicado.get("cuenta").asText()).isEqualTo("0011223344");
        assertThat(aplicado.get("monto").asLong()).isEqualTo(100);
        assertThat(aplicado.get("aplicadoEn").isNull()).isFalse();
        assertThat(aplicado.get("reversadoEn").isNull()).isTrue();

        reversar(x);
        JsonNode reversado = get("/cargos/" + x, tokenDeUsuario(), JsonNode.class).getBody();
        assertThat(reversado.get("estado").asText()).isEqualTo("REVERSADO");
        assertThat(reversado.get("reversadoEn").isNull()).isFalse();
    }

    @Test
    void consultaDeUnCargoRechazadoOInexistenteEs404() {
        UUID rechazado = UUID.randomUUID();
        cargar(rechazado, "0011223345", 999_999_999L);

        for (UUID id : new UUID[] {rechazado, UUID.randomUUID()}) {
            var r = get("/cargos/" + id, tokenDeUsuario(), JsonNode.class);
            assertThat(r.getStatusCode().value()).isEqualTo(404);
            assertThat(r.getBody().get("codigo").asText()).isEqualTo("CARGO_NO_ENCONTRADO");
        }
    }

    @Test
    void idOperacionQueNoEsUuidEs400() {
        var consulta = get("/cargos/123", tokenDeUsuario(), JsonNode.class);
        var reversa = post("/cargos/123/reversa", null, tokenDeUsuario(), JsonNode.class);

        assertThat(consulta.getStatusCode().value()).isEqualTo(400);
        assertThat(consulta.getBody().get("errores").get(0).get("campo").asText()).isEqualTo("idOperacion");
        assertThat(reversa.getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void reversaRestituyeElSaldoYEsIdempotente() {
        UUID x = UUID.randomUUID();
        cargar(x, "0011223344", 120_000_000L);

        JsonNode primera = reversar(x);
        JsonNode segunda = reversar(x);

        assertThat(primera.get("resultado").asText()).isEqualTo("REVERSADA");
        assertThat(primera.get("saldoResultante").asLong()).isEqualTo(2_000_000_000L);
        assertThat(segunda).isEqualTo(primera);
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(movimientos(x)).isEqualTo(2);
    }

    @Test
    void reversaSinCargoEsNoAplicaConSaldoNulo() {
        JsonNode r = reversar(UUID.randomUUID());

        assertThat(r.get("resultado").asText()).isEqualTo("NO_APLICA");
        assertThat(r.get("saldoResultante").isNull()).isTrue();
    }

    @Test
    void reversaSobreUnaCuentaBloqueadaDespuesDelCargoSePermite() {
        UUID x = UUID.randomUUID();
        cargar(x, "0011223344", 100);
        jdbc.update("update cuenta set estado = 'BLOQUEADA' where numero = '0011223344'");

        assertThat(reversar(x).get("resultado").asText()).isEqualTo("REVERSADA");
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
    }

    @Test
    void siLaReversaLlegaAntesQueElCargoElCargoPosteriorEs409() {
        UUID x = UUID.randomUUID();
        assertThat(reversar(x).get("resultado").asText()).isEqualTo("NO_APLICA");
        assertThat(reversar(x).get("resultado").asText()).isEqualTo("NO_APLICA");

        var r = post("/cargos", cargo(x, "0011223344", 100), tokenDeUsuario(), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(409);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("CARGO_REVERSADO");
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(movimientos(x)).isZero();
        assertThat(get("/cargos/" + x, tokenDeUsuario(), JsonNode.class).getStatusCode().value()).isEqualTo(404);
    }
}
