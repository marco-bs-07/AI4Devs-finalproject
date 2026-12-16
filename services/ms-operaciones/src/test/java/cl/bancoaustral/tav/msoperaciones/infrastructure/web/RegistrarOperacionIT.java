package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/** POST /operaciones contra PostgreSQL y los servicios simulados con WireMock (spec HU-03, T4 y T4b). */
class RegistrarOperacionIT extends BaseOperacionesIT {

    private final ObjectMapper json = new ObjectMapper();

    private JsonNode leer(ResponseEntity<String> r) throws Exception {
        return json.readTree(r.getBody());
    }

    private static Map<String, String> con(String campo, String valorJson) {
        var m = new HashMap<String, String>();
        m.put(campo, valorJson);
        return m;
    }

    private void assertError(ResponseEntity<String> r, int estado, String codigo, String campo, String codigoCampo)
            throws Exception {
        assertThat(r.getStatusCode().value()).as(r.getBody()).isEqualTo(estado);
        assertThat(r.getHeaders().getContentType().toString()).startsWith("application/problem+json");
        JsonNode cuerpo = leer(r);
        assertThat(cuerpo.path("codigo").asText()).isEqualTo(codigo);
        if (campo != null) {
            assertThat(cuerpo.path("errores")).hasSize(1);
            assertThat(cuerpo.path("errores").get(0).path("campo").asText()).isEqualTo(campo);
            assertThat(cuerpo.path("errores").get(0).path("codigo").asText()).isEqualTo(codigoCampo);
        }
        assertThat(operaciones()).as("no se crea la operación").isZero();
    }

    @Test
    void registroExitosoCreaLaOperacionYSuHistorial() throws Exception {
        var r = llamar(HttpMethod.POST, feliz(), token(ana()), "cid-registro-0001");

        assertThat(r.getStatusCode().value()).as(r.getBody()).isEqualTo(201);
        JsonNode op = leer(r);
        // HU-06: el 201 indica dónde consultar la operación
        assertThat(r.getHeaders().getLocation()).hasToString("/operaciones/" + op.path("id").asText());
        assertThat(op.path("numero").asLong()).isGreaterThanOrEqualTo(1000);
        assertThat(op.path("estado").asText()).isEqualTo("REGISTRADA");
        assertThat(op.path("estadoCargo").asText()).isEqualTo("SIN_CARGO");
        assertThat(op.path("cuentaCargo").asText()).isEqualTo("0011223344");
        assertThat(op.path("rutBeneficiario").asText()).isEqualTo("76543210-3");
        assertThat(op.path("bancoAbonoNombre").asText()).isEqualTo("Banco Cordillera");
        assertThat(op.path("monto").isIntegralNumber()).isTrue();
        assertThat(op.path("monto").asLong()).isEqualTo(120_000_000L);
        assertThat(op.path("fechaCurse").asText()).isEqualTo("2026-12-15");
        assertThat(op.path("glosa").asText()).isEqualTo("Pago proveedor");
        assertThat(op.path("creadoEn").asText()).isEqualTo("2026-12-14T10:15:30-03:00");

        var fila = jdbc.queryForMap("select * from operacion where id = ?::uuid", op.path("id").asText());
        assertThat(fila.get("empresa_id").toString()).isEqualTo(LOS_ROBLES.toString());
        assertThat(fila.get("rut_empresa")).isEqualTo("76123456-0");
        assertThat(fila.get("usuario_registro_id").toString()).isEqualTo(ANA.toString());
        assertThat(fila.get("banco_abono_nombre")).isEqualTo("Banco Cordillera");
        assertThat(fila.get("moneda")).isEqualTo("CLP");
        assertThat(fila.get("version")).isEqualTo(0);

        var historial = jdbc.queryForList("select * from historial_estado where operacion_id = ?::uuid",
                op.path("id").asText());
        assertThat(historial).hasSize(1);
        assertThat(historial.getFirst().get("evento")).isEqualTo("REGISTRO");
        assertThat(historial.getFirst().get("estado_anterior")).isNull();
        assertThat(historial.getFirst().get("estado_nuevo")).isEqualTo("REGISTRADA");
        assertThat(historial.getFirst().get("usuario_id").toString()).isEqualTo(ANA.toString());

        // Propaga el JWT del usuario (no uno de servicio) y el correlation-id a los tres servicios
        for (var ruta : new String[] {"/dias-habiles/2026-12-15", "/bancos/102", "/cuentas?rutTitular=76123456-0"}) {
            SERVICIOS.verify(1, getRequestedFor(urlEqualTo(ruta))
                    .withHeader("Authorization", matching("Bearer .+"))
                    .withHeader("X-Correlation-Id", equalTo("cid-registro-0001")));
        }
        var autorizacion = SERVICIOS.findAll(getRequestedFor(urlEqualTo("/bancos/102"))).getFirst()
                .getHeader("Authorization").substring(7);
        assertThat(jwt.verificar(autorizacion).contexto()).hasValueSatisfying(c -> {
            assertThat(c.usuarioId()).isEqualTo(ANA);
            assertThat(c.empresaRut()).isEqualTo("76123456-0");
        });
    }

    @Test
    void losNumerosSonCorrelativosYLosDuplicadosSePermiten() throws Exception {
        long primero = leer(registrar(feliz(), token(ana()))).path("numero").asLong();
        long segundo = leer(registrar(feliz(), token(ana()))).path("numero").asLong();

        assertThat(segundo).isGreaterThan(primero);
        assertThat(operaciones()).isEqualTo(2);
    }

    @Test
    void rutInvalidoDevuelveRutInvalido() throws Exception {
        assertError(registrar(cuerpo(con("rutBeneficiario", "\"76.543.210-9\"")), token(ana())), 400, "RUT_INVALIDO",
                "rutBeneficiario", "RUT_INVALIDO");
    }

    @Test
    void elDvKMinusculaSeGuardaEnMayuscula() throws Exception {
        var r = registrar(cuerpo(con("rutBeneficiario", "\"10000013-k\"")), token(ana()));
        assertThat(r.getStatusCode().value()).as(r.getBody()).isEqualTo(201);
        assertThat(leer(r).path("rutBeneficiario").asText()).isEqualTo("10000013-K");
    }

    @Test
    void variosErroresVanJuntosConSolicitudInvalida() throws Exception {
        var cambios = new HashMap<String, String>();
        cambios.put("rutBeneficiario", "\"1-2\"");
        cambios.put("monto", "0");
        cambios.put("cuentaCargo", null);
        var r = registrar(cuerpo(cambios), token(ana()));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        JsonNode cuerpo = leer(r);
        assertThat(cuerpo.path("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        assertThat(cuerpo.path("errores")).hasSize(3);
        assertThat(cuerpo.toString()).contains("{\"campo\":\"cuentaCargo\",\"codigo\":\"OBLIGATORIO\"}",
                "{\"campo\":\"rutBeneficiario\",\"codigo\":\"RUT_INVALIDO\"}",
                "{\"campo\":\"monto\",\"codigo\":\"MONTO_INVALIDO\"}");
        SERVICIOS.verify(0, getRequestedFor(urlPathMatching(".*")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "\"120000000\"", "1.5", "120000000.0", "1e3", "1000000000000000",
        "99999999999999999999", "true"})
    void montoInvalido(String monto) throws Exception {
        assertError(registrar(cuerpo(con("monto", monto)), token(ana())), 400, "MONTO_INVALIDO", "monto",
                "MONTO_INVALIDO");
    }

    @Test
    void montoSinTopeDeNegocioNiValidacionDePoderes() throws Exception {
        var r = registrar(cuerpo(con("monto", "5000000000")), token(ana()));
        assertThat(r.getStatusCode().value()).isEqualTo(201);
        assertThat(registrar(cuerpo(con("monto", "999999999999999")), token(ana())).getStatusCode().value())
                .isEqualTo(201);
    }

    @ParameterizedTest(name = "{0}={1} → {2}")
    @CsvSource(delimiter = '|', value = {
        "cuentaCargo|\"12a\"|VALOR_INVALIDO", "cuentaCargo|\"123456789012345678901\"|VALOR_INVALIDO",
        "cuentaCargo|1234|VALOR_INVALIDO", "cuentaAbono|\"\"|OBLIGATORIO",
        "bancoAbonoCodigo|\"10\"|VALOR_INVALIDO", "bancoAbonoCodigo|102|VALOR_INVALIDO",
        "nombreBeneficiario|\"A\"|LONGITUD_INVALIDA", "nombreBeneficiario|\"   \"|OBLIGATORIO",
        "glosa|42|VALOR_INVALIDO", "fechaCurse|\"2026-02-30\"|VALOR_INVALIDO",
        "fechaCurse|\"2026-12-15T10:00:00\"|VALOR_INVALIDO", "fechaCurse|null|OBLIGATORIO"})
    void cadaCampoInvalidoSeInforma(String campo, String valor, String codigo) throws Exception {
        assertError(registrar(cuerpo(con(campo, valor)), token(ana())), 400, "SOLICITUD_INVALIDA", campo, codigo);
    }

    @Test
    void bordesDeNombreGlosaYCuentas() throws Exception {
        assertError(registrar(cuerpo(con("glosa", "\"" + "G".repeat(101) + "\"")), token(ana())), 400,
                "SOLICITUD_INVALIDA", "glosa", "LONGITUD_INVALIDA");

        var cambios = new HashMap<String, String>();
        cambios.put("nombreBeneficiario", "\"" + "N".repeat(120) + "\"");
        cambios.put("glosa", "\"" + "G".repeat(100) + "\"");
        cambios.put("cuentaAbono", "\"" + "9".repeat(20) + "\"");
        assertThat(registrar(cuerpo(cambios), token(ana())).getStatusCode().value()).isEqualTo(201);
    }

    @Test
    void unNulEnElNombreEs400YNo500() throws Exception {
        assertError(registrar(cuerpo(con("nombreBeneficiario", "\"Servicios\\u0000Andes\"")), token(ana())), 400,
                "SOLICITUD_INVALIDA", "nombreBeneficiario", "VALOR_INVALIDO");
    }

    @Test
    void siLaBaseNoRespondeATiempoEs503YNoQuedaOperacion() throws Exception {
        // Otra conexión bloquea la tabla: el INSERT espera y lo cancela el statement_timeout (1 s) del registro
        try (var bloqueo = java.sql.DriverManager.getConnection(POSTGRES.getJdbcUrl(), "operaciones", CLAVE)) {
            bloqueo.setAutoCommit(false);
            bloqueo.createStatement().execute("lock table operaciones.operacion in access exclusive mode");
            var r = registrar(feliz(), token(ana()));
            assertThat(r.getStatusCode().value()).isEqualTo(503);
            assertThat(leer(r).path("codigo").asText()).isEqualTo("SERVICIO_NO_DISPONIBLE");
            bloqueo.rollback();
        }
        assertThat(operaciones()).isZero();
    }

    @Test
    void glosaVaciaSeGuardaComoNula() throws Exception {
        var r = registrar(cuerpo(con("glosa", "\"  \"")), token(ana()));
        assertThat(r.getStatusCode().value()).isEqualTo(201);
        assertThat(jdbc.queryForObject("select glosa from operacion", String.class)).isNull();
    }

    @Test
    void jsonMalFormadoOQueNoEsObjeto() throws Exception {
        for (String malo : new String[] {"{\"cuentaCargo\":", "[]", "\"texto\"", ""}) {
            var r = registrar(malo, token(ana()));
            assertThat(r.getStatusCode().value()).as(malo).isEqualTo(400);
            assertThat(leer(r).path("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        }
        assertThat(operaciones()).isZero();
    }

    @Test
    void asignacionMasivaSeIgnora() throws Exception {
        var cambios = new HashMap<String, String>();
        cambios.put("estado", "\"LIBERADA\"");
        cambios.put("estadoCargo", "\"APLICADO\"");
        cambios.put("numero", "1");
        cambios.put("empresaId", "\"" + PACIFICO + "\"");
        cambios.put("usuarioRegistroId", "\"" + BRUNO + "\"");
        var r = registrar(cuerpo(cambios), token(ana()));

        assertThat(r.getStatusCode().value()).isEqualTo(201);
        JsonNode op = leer(r);
        assertThat(op.path("estado").asText()).isEqualTo("REGISTRADA");
        assertThat(op.path("estadoCargo").asText()).isEqualTo("SIN_CARGO");
        assertThat(op.path("numero").asLong()).isGreaterThanOrEqualTo(1000);
        var fila = jdbc.queryForMap("select empresa_id, usuario_registro_id from operacion");
        assertThat(fila.get("empresa_id").toString()).isEqualTo(LOS_ROBLES.toString());
        assertThat(fila.get("usuario_registro_id").toString()).isEqualTo(ANA.toString());
    }

    @Test
    void fechaNoHabilDevuelveFechaNoHabil() throws Exception {
        SERVICIOS.stubFor(get(urlPathEqualTo("/dias-habiles/2026-12-19")).atPriority(1)
                .willReturn(okJson("{\"fecha\":\"2026-12-19\",\"habil\":false,\"motivo\":\"FIN_DE_SEMANA\"}")));
        SERVICIOS.stubFor(get(urlPathEqualTo("/dias-habiles/2026-12-25")).atPriority(1)
                .willReturn(okJson("{\"fecha\":\"2026-12-25\",\"habil\":false,\"motivo\":\"FERIADO\"}")));

        assertError(registrar(cuerpo(con("fechaCurse", "\"2026-12-19\"")), token(ana())), 400, "FECHA_NO_HABIL",
                "fechaCurse", "FECHA_NO_HABIL");
        assertError(registrar(cuerpo(con("fechaCurse", "\"2026-12-25\"")), token(ana())), 400, "FECHA_NO_HABIL",
                "fechaCurse", "FECHA_NO_HABIL");
        SERVICIOS.verify(0, getRequestedFor(urlPathMatching("/bancos/.*")));
    }

    @Test
    void el31DeDiciembreNoEsHabil() throws Exception {
        reloj.fijar(LocalDateTime.of(2026, 12, 28, 9, 0));
        SERVICIOS.stubFor(get(urlPathEqualTo("/dias-habiles/2026-12-31")).atPriority(1)
                .willReturn(okJson("{\"fecha\":\"2026-12-31\",\"habil\":false,\"motivo\":\"FERIADO\"}")));

        assertError(registrar(cuerpo(con("fechaCurse", "\"2026-12-31\"")), token(ana())), 400, "FECHA_NO_HABIL",
                "fechaCurse", "FECHA_NO_HABIL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-12-13", "2026-12-30"})
    void fechaFueraDeRangoNoConsultaElCalendario(String fecha) throws Exception {
        assertError(registrar(cuerpo(con("fechaCurse", "\"" + fecha + "\"")), token(ana())), 400,
                "FECHA_FUERA_RANGO", "fechaCurse", "FECHA_FUERA_RANGO");
        SERVICIOS.verify(0, getRequestedFor(urlPathMatching("/dias-habiles/.*")));
    }

    @Test
    void calendarioNoDisponibleEsFechaFueraDeRango() throws Exception {
        SERVICIOS.stubFor(get(urlPathEqualTo("/dias-habiles/2026-12-15")).atPriority(1).willReturn(aResponse()
                .withStatus(422).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":422,\"codigo\":\"CALENDARIO_NO_DISPONIBLE\"}")));

        assertError(registrar(feliz(), token(ana())), 400, "FECHA_FUERA_RANGO", "fechaCurse", "FECHA_FUERA_RANGO");
    }

    @Test
    void corteHorarioDesdeLas16ConFechaDeHoy() throws Exception {
        reloj.fijar(LocalDateTime.of(2026, 12, 14, 16, 0, 0));
        assertError(registrar(cuerpo(con("fechaCurse", "\"2026-12-14\"")), token(ana())), 422, "CORTE_HORARIO",
                "fechaCurse", "CORTE_HORARIO");
        SERVICIOS.verify(0, getRequestedFor(urlPathMatching(".*")));

        assertThat(registrar(feliz(), token(ana())).getStatusCode().value()).as("mañana sí").isEqualTo(201);
    }

    @Test
    void a1559ConFechaDeHoySeRegistra() {
        reloj.fijar(LocalDateTime.of(2026, 12, 14, 15, 59, 59));
        assertThat(registrar(cuerpo(con("fechaCurse", "\"2026-12-14\"")), token(ana())).getStatusCode().value())
                .isEqualTo(201);
    }

    @Test
    void cuentaAbonoIgualALaCargoEnBancoAustral() throws Exception {
        var cambios = new HashMap<String, String>();
        cambios.put("bancoAbonoCodigo", "\"101\"");
        cambios.put("cuentaAbono", "\"0011223344\"");
        assertError(registrar(cuerpo(cambios), token(ana())), 422, "CUENTA_ABONO_IGUAL_CARGO", "cuentaAbono",
                "CUENTA_ABONO_IGUAL_CARGO");

        cambios.put("cuentaAbono", "\"0011223345\"");
        var r = registrar(cuerpo(cambios), token(ana()));
        assertThat(r.getStatusCode().value()).as("otra cuenta de la misma empresa").isEqualTo(201);
        assertThat(leer(r).path("bancoAbonoNombre").asText()).isEqualTo("Banco Austral");
    }

    @ParameterizedTest
    @ValueSource(strings = {"105", "106", "107", "999"})
    void bancoQueNoParticipaEnLbtr(String codigo) throws Exception {
        assertError(registrar(cuerpo(con("bancoAbonoCodigo", "\"" + codigo + "\"")), token(ana())), 422,
                "BANCO_NO_PARTICIPA", "bancoAbonoCodigo", "BANCO_NO_PARTICIPA");
        SERVICIOS.verify(0, getRequestedFor(urlPathEqualTo("/cuentas")));
    }

    @Test
    void cuentaCargoAjenaNoPertenece() throws Exception {
        assertError(registrar(cuerpo(con("cuentaCargo", "\"0022334455\"")), token(ana())), 422,
                "CUENTA_NO_PERTENECE", "cuentaCargo", "CUENTA_NO_PERTENECE");
        assertError(registrar(cuerpo(con("cuentaCargo", "\"9999999999\"")), token(ana())), 422,
                "CUENTA_NO_PERTENECE", "cuentaCargo", "CUENTA_NO_PERTENECE");
    }

    @Test
    void laCuentaBloqueadaSePuedeRegistrar() {
        assertThat(registrar(cuerpo(con("cuentaCargo", "\"0011223346\"")), token(ana())).getStatusCode().value())
                .isEqualTo(201);
    }

    @Test
    void elenaRegistraConLasCuentasDeComercialPacifico() throws Exception {
        assertError(registrar(feliz(), token(elenaEnPacifico())), 422, "CUENTA_NO_PERTENECE", "cuentaCargo",
                "CUENTA_NO_PERTENECE");

        var r = registrar(cuerpo(con("cuentaCargo", "\"0022334455\"")), token(elenaEnPacifico()));
        assertThat(r.getStatusCode().value()).as(r.getBody()).isEqualTo(201);
        assertThat(jdbc.queryForObject("select rut_empresa from operacion", String.class)).isEqualTo("77654321-7");
        assertThat(jdbc.queryForObject("select empresa_id from operacion", Object.class).toString())
                .isEqualTo(PACIFICO.toString());
        SERVICIOS.verify(2, getRequestedFor(urlEqualTo("/cuentas?rutTitular=77654321-7")));
    }

    @Test
    void feriadosCaidoEs503() throws Exception {
        SERVICIOS.stubFor(get(urlPathMatching("/dias-habiles/.*")).atPriority(1)
                .willReturn(aResponse().withStatus(500)));
        assertError(registrar(feliz(), token(ana())), 503, "SERVICIO_NO_DISPONIBLE", null, null);
        SERVICIOS.verify(0, getRequestedFor(urlPathMatching("/bancos/.*")));
    }

    @Test
    void bancosConTimeoutEs503() throws Exception {
        SERVICIOS.stubFor(get(urlPathEqualTo("/bancos/102")).atPriority(0)
                .willReturn(okJson("{}").withFixedDelay(1500)));
        assertError(registrar(feliz(), token(ana())), 503, "SERVICIO_NO_DISPONIBLE", null, null);
        SERVICIOS.verify(0, getRequestedFor(urlPathEqualTo("/cuentas")));
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 400, 500})
    void coreConErrorEs503(int estado) throws Exception {
        SERVICIOS.stubFor(get(urlEqualTo("/cuentas?rutTitular=76123456-0")).atPriority(0)
                .willReturn(aResponse().withStatus(estado)));
        assertError(registrar(feliz(), token(ana())), 503, "SERVICIO_NO_DISPONIBLE", null, null);
    }

    @Test
    void respuestaFueraDeContratoEs503() throws Exception {
        SERVICIOS.stubFor(get(urlPathEqualTo("/bancos/102")).atPriority(0).willReturn(okJson("{\"codigo\":\"102\"}")));
        assertError(registrar(feliz(), token(ana())), 503, "SERVICIO_NO_DISPONIBLE", null, null);
    }

    @Test
    void servicioApagadoEs503() throws Exception {
        SERVICIOS.stubFor(get(urlPathMatching("/dias-habiles/.*")).atPriority(0).willReturn(aResponse()
                .withFault(com.github.tomakehurst.wiremock.http.Fault.CONNECTION_RESET_BY_PEER)));
        assertError(registrar(feliz(), token(ana())), 503, "SERVICIO_NO_DISPONIBLE", null, null);
    }
}
