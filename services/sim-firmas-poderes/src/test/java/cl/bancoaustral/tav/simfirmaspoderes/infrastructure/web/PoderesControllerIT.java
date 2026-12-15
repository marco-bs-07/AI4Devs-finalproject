package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.simfirmaspoderes.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ResponseEntity;

/** T9, T10, T11 y T14b de la spec HU-12b: los endpoints contra PostgreSQL con V2 y la semilla. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class PoderesControllerIT extends BasePostgresIT {

    static final String BRUNO = "13579246-2";
    static final String CARLA = "15975346-8";
    static final String DIEGO = "16482937-5";
    static final String ELENA = "18765432-7";
    static final String FELIPE = "9876543-3";
    static final String CUENTA_PRUEBA = "90000000001";

    @AfterEach
    void borrarGruposDePrueba() {
        jdbc.update("delete from grupo_miembro where grupo_id in (select id from grupo_poder where cuenta = ?)",
                CUENTA_PRUEBA);
        jdbc.update("delete from grupo_poder where cuenta = ?", CUENTA_PRUEBA);
    }

    static String cuerpo(String cuenta, Object monto, String firmante, String... previos) {
        var lista = new ArrayList<String>();
        for (String p : previos) {
            lista.add("\"" + p + "\"");
        }
        return "{\"cuenta\":\"%s\",\"monto\":%s,\"rutFirmante\":\"%s\",\"firmantesPrevios\":[%s]}"
                .formatted(cuenta, monto, firmante, String.join(",", lista));
    }

    ResponseEntity<JsonNode> evaluar(String json) {
        return post("/poderes/evaluar-firma", json, tokenDeUsuario(), JsonNode.class);
    }

    void esperar(String json, String resultado, String grupo) {
        var r = evaluar(json);
        assertThat(r.getStatusCode().value()).as(json).isEqualTo(200);
        assertThat(r.getBody().get("resultado").asText()).as(json).isEqualTo(resultado);
        if (grupo == null) {
            assertThat(r.getBody().get("grupo").isNull()).as(json).isTrue();
        } else {
            assertThat(r.getBody().get("grupo").asText()).as(json).isEqualTo(grupo);
        }
    }

    static List<String> campos(JsonNode problema) {
        var campos = new ArrayList<String>();
        problema.get("errores").forEach(e -> campos.add(e.get("campo").asText() + ":" + e.get("codigo").asText()));
        return campos;
    }

    // --- T9: casos del issue con la semilla

    @Test
    void casosDelIssueConLaSemilla() {
        esperar(cuerpo("0011223344", 10_000_000, BRUNO), "FIRMA_COMPLETA", "Gerencia General");
        esperar(cuerpo("0011223344", 10_000_000, ELENA), "MONTO_EXCEDIDO", null);
        esperar(cuerpo("0011223344", 10_000_000, FELIPE), "SIN_PODERES", null);
        esperar(cuerpo("0011223344", 120_000_000, CARLA), "FIRMA_PARCIAL", "Directorio");
        esperar(cuerpo("0011223344", 120_000_000, DIEGO, CARLA), "FIRMA_COMPLETA", "Directorio");
    }

    @Test
    void variosCompletosGanaElDeMenorLimite() {
        esperar(cuerpo("0011223344", 10_000_000, DIEGO, CARLA, BRUNO), "FIRMA_COMPLETA", "Gerencia General");
    }

    @Test
    void lasCuentasDeLosEscenariosDeHu05TambienTienenPoderes() {
        for (String cuenta : List.of("0011223345", "0011223346", "0011223347")) {
            esperar(cuerpo(cuenta, 10_000_000, BRUNO), "FIRMA_COMPLETA", "Gerencia General");
        }
    }

    @Test
    void cuentaDePacificoOSinCerosNoTienePoderes() {
        esperar(cuerpo("0022334455", 1, BRUNO), "SIN_PODERES", null);
        esperar(cuerpo("11223344", 1, BRUNO), "SIN_PODERES", null);
    }

    @Test
    void grupoNoVigenteNoCuenta() {
        jdbc.update("insert into grupo_poder values ('99999999-0000-4000-8000-000000000001', ?, '76123456-0', "
                + "'Revocado', 'INDIVIDUAL', 500000000, false)", CUENTA_PRUEBA);
        jdbc.update("insert into grupo_miembro values ('99999999-0000-4000-8000-000000000001', ?, 'Felipe')", FELIPE);

        esperar(cuerpo(CUENTA_PRUEBA, 1, FELIPE), "SIN_PODERES", null);
        assertThat(get("/poderes/cuentas/" + CUENTA_PRUEBA, tokenDeUsuario(), JsonNode.class).getBody().get(0)
                        .get("vigente").asBoolean()).isFalse();
    }

    /** Revisión adversarial, hallazgo 1: un grupo corrupto en la BD no rompe la evaluación del resto. */
    @Test
    void grupoSinMiembrosOConRutInvalidoSeDescartaSinError500() {
        jdbc.update("insert into grupo_poder values ('99999999-0000-4000-8000-000000000002', ?, '76123456-0', "
                + "'Vacío', 'INDIVIDUAL', 500000000, true)", CUENTA_PRUEBA);
        jdbc.update("insert into grupo_poder values ('99999999-0000-4000-8000-000000000003', ?, '76123456-0', "
                + "'Corrupto', 'INDIVIDUAL', 500000000, true)", CUENTA_PRUEBA);
        jdbc.update("insert into grupo_miembro values ('99999999-0000-4000-8000-000000000003', '13579246-3', 'X')");
        jdbc.update("insert into grupo_poder values ('99999999-0000-4000-8000-000000000004', ?, '76123456-0', "
                + "'Sano', 'INDIVIDUAL', 50000000, true)", CUENTA_PRUEBA);
        jdbc.update("insert into grupo_miembro values ('99999999-0000-4000-8000-000000000004', ?, 'Bruno')", BRUNO);

        esperar(cuerpo(CUENTA_PRUEBA, 10_000_000, BRUNO), "FIRMA_COMPLETA", "Sano");
    }

    @Test
    void evaluarNoModificaDatos() {
        int grupos = filas("grupo_poder");
        int miembros = filas("grupo_miembro");
        for (int i = 0; i < 5; i++) {
            evaluar(cuerpo("0011223344", 120_000_000, CARLA));
            evaluar(cuerpo("0011223344", 120_000_000, DIEGO, CARLA));
        }
        assertThat(filas("grupo_poder")).isEqualTo(grupos);
        assertThat(filas("grupo_miembro")).isEqualTo(miembros);
    }

    // --- T10: validación

    @Test
    void limitesValidosDelMontoYDeLosPrevios() {
        esperar(cuerpo("0011223344", 1, BRUNO), "FIRMA_COMPLETA", "Gerencia General");
        esperar(cuerpo("0011223344", 999_999_999_999_999L, BRUNO), "MONTO_EXCEDIDO", null);
        esperar("{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"" + BRUNO + "\"}",
                "FIRMA_COMPLETA", "Gerencia General");
        esperar("{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"" + BRUNO + "\",\"firmantesPrevios\":null}",
                "FIRMA_COMPLETA", "Gerencia General");
        esperar(cuerpo("0011223344", 120_000_000, CARLA, Collections.nCopies(20, FELIPE).toArray(String[]::new)),
                "FIRMA_PARCIAL", "Directorio");
        esperar(cuerpo("0011223344", 120_000_000, CARLA, CARLA, CARLA), "FIRMA_PARCIAL", "Directorio");
        esperar("{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"" + BRUNO + "\",\"rutEmpresa\":\"x\"}",
                "FIRMA_COMPLETA", "Gerencia General");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
            "{\"monto\":1,\"rutFirmante\":\"13579246-2\"}                                  | cuenta:OBLIGATORIO",
            "{\"cuenta\":\"0011223344\",\"rutFirmante\":\"13579246-2\"}                     | monto:OBLIGATORIO",
            "{\"cuenta\":\"0011223344\",\"monto\":1}                                        | rutFirmante:OBLIGATORIO",
            "{\"cuenta\":\"0011223344\",\"monto\":0,\"rutFirmante\":\"13579246-2\"}         | monto:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":-5,\"rutFirmante\":\"13579246-2\"}        | monto:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1000000000000000,\"rutFirmante\":\"13579246-2\"} | monto:VALOR_INVALIDO",
            "{\"cuenta\":\"\",\"monto\":1,\"rutFirmante\":\"13579246-2\"}                   | cuenta:OBLIGATORIO",
            "{\"cuenta\":\"00112233a4\",\"monto\":1,\"rutFirmante\":\"13579246-2\"}         | cuenta:VALOR_INVALIDO",
            "{\"cuenta\":\"123456789012345678901\",\"monto\":1,\"rutFirmante\":\"13579246-2\"} | cuenta:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13.579.246-2\"}       | rutFirmante:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13579246-3\"}         | rutFirmante:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"10000013-k\"}         | rutFirmante:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13579246-2\",\"firmantesPrevios\":[\"15975346-9\"]} | firmantesPrevios[0]:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13579246-2\",\"firmantesPrevios\":[\"15.975.346-8\"]} | firmantesPrevios[0]:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13579246-2\",\"firmantesPrevios\":[\"10000013-k\"]} | firmantesPrevios[0]:VALOR_INVALIDO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"\"}                  | rutFirmante:OBLIGATORIO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"  \"}                | rutFirmante:OBLIGATORIO",
            "{\"cuenta\":\" \",\"monto\":1,\"rutFirmante\":\"13579246-2\"}                  | cuenta:OBLIGATORIO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13579246-2\",\"firmantesPrevios\":[\"  \"]} | firmantesPrevios[0]:OBLIGATORIO",
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13579246-2\",\"firmantesPrevios\":[\"15975346-8\",null]} | firmantesPrevios[1]:OBLIGATORIO",
    })
    void validacionDeCampos(String json, String error) {
        var r = evaluar(json);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        assertThat(campos(r.getBody())).containsExactly(error.trim());
    }

    @Test
    void todosLosErroresVanEnUnSolo400() {
        var r = evaluar("{\"cuenta\":\"0011223344\",\"monto\":0,\"rutFirmante\":\"13579246-3\"}");
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(campos(r.getBody()))
                .containsExactlyInAnyOrder("monto:VALOR_INVALIDO", "rutFirmante:VALOR_INVALIDO");
    }

    @Test
    void masDeVeintePreviosEsInvalido() {
        var r = evaluar(cuerpo("0011223344", 1, BRUNO, Collections.nCopies(21, FELIPE).toArray(String[]::new)));
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(campos(r.getBody())).contains("firmantesPrevios:LONGITUD_INVALIDA");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "\"100\"", "1e6", "9223372036854775808", "true"})
    void montoQueNoEsEnteroEsSolicitudInvalidaNoError500(String monto) {
        var r = evaluar(cuerpo("0011223344", monto, BRUNO));
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "no es json", "[]"})
    void cuerpoVacioONoJsonEs400(String json) {
        var r = evaluar(json);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        // Sin errores por campo: el manejador común omite errores[] cuando la lista está vacía.
        assertThat(r.getBody().path("errores").isMissingNode() || r.getBody().path("errores").isEmpty()).isTrue();
    }

    // --- T11: consulta de grupos

    @Test
    void gruposDeLaCuentaOrdenadosConSusMiembros() {
        JsonNode r = get("/poderes/cuentas/0011223344", tokenDeUsuario(), JsonNode.class).getBody();

        assertThat(r).hasSize(3);
        assertThat(r.get(0).get("nombre").asText()).isEqualTo("Jefatura");
        assertThat(r.get(1).get("nombre").asText()).isEqualTo("Gerencia General");
        assertThat(r.get(2).get("nombre").asText()).isEqualTo("Directorio");
        assertThat(r.get(2).get("tipo").asText()).isEqualTo("CONJUNTO");
        assertThat(r.get(2).get("montoLimite").asLong()).isEqualTo(500_000_000L);
        assertThat(r.get(2).get("vigente").asBoolean()).isTrue();
        assertThat(r.get(2).get("miembros").get(0).get("rut").asText()).isEqualTo(CARLA);
        assertThat(r.get(2).get("miembros").get(0).get("nombre").asText()).isEqualTo("Carla Apoderada");
        assertThat(r.get(2).get("miembros").get(1).get("rut").asText()).isEqualTo(DIEGO);
    }

    @Test
    void cuentaSinGruposDevuelveListaVacia() {
        var r = get("/poderes/cuentas/0022334455", tokenDeUsuario(), JsonNode.class);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"00112233a4", "123456789012345678901"})
    void cuentaInvalidaEnLaConsultaEs400(String cuenta) {
        var r = get("/poderes/cuentas/" + cuenta, tokenDeUsuario(), JsonNode.class);
        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(campos(r.getBody())).containsExactly("cuenta:VALOR_INVALIDO");
    }

    // --- T14b: logs

    @Test
    void laCuentaSeRegistraEnmascarada(CapturedOutput salida) {
        evaluar(cuerpo("0011223344", 10_000_000, BRUNO));
        assertThat(salida.getOut()).contains("cuenta=****3344").doesNotContain("0011223344");
    }
}
