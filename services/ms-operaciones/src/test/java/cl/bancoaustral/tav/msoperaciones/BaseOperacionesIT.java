package cl.bancoaustral.tav.msoperaciones;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.comun.seguridad.JwtInterno;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Base de los IT de HU-03: PostgreSQL compartido (db/init real), los tres servicios que consulta el registro
 * simulados con WireMock según los contratos de readme §2.2 y un reloj ajustable (lunes 14-12-2026, 10:15:30).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(BaseOperacionesIT.RelojConfig.class)
public abstract class BaseOperacionesIT {

    protected static final String SECRETO = "secreto-jwt-interno-solo-para-tests-32b";
    protected static final String CLAVE = "clave-solo-test";
    public static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 14, 10, 15, 30);

    public static final UUID ANA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    public static final UUID BRUNO = UUID.fromString("a0000000-0000-4000-8000-000000000002");
    public static final UUID CARLA = UUID.fromString("a0000000-0000-4000-8000-000000000003");
    public static final UUID DIEGO = UUID.fromString("a0000000-0000-4000-8000-000000000004");
    public static final UUID ELENA = UUID.fromString("a0000000-0000-4000-8000-000000000005");
    public static final UUID FELIPE = UUID.fromString("a0000000-0000-4000-8000-000000000006");
    public static final UUID LOS_ROBLES = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    public static final UUID PACIFICO = UUID.fromString("e0000000-0000-4000-8000-000000000002");

    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.12-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../db/init/01-schemas.sh", 0755),
                    "/docker-entrypoint-initdb.d/01-schemas.sh")
            .withEnv(Map.of("DB_PASSWORD_USUARIOS", CLAVE, "DB_PASSWORD_OPERACIONES", CLAVE,
                    "DB_PASSWORD_FERIADOS", CLAVE, "DB_PASSWORD_BANCOS", CLAVE, "DB_PASSWORD_PODERES", CLAVE,
                    "DB_PASSWORD_CORE", CLAVE));

    protected static final WireMockServer SERVICIOS = new WireMockServer(WireMockConfiguration.options().dynamicPort());

    static {
        POSTGRES.start();
        SERVICIOS.start();
    }

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registro.add("spring.datasource.username", () -> "operaciones");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> SECRETO);
        registro.add("tav.servicios.feriados.url", SERVICIOS::baseUrl);
        registro.add("tav.servicios.bancos.url", SERVICIOS::baseUrl);
        registro.add("tav.servicios.core.url", SERVICIOS::baseUrl);
        registro.add("tav.servicios.poderes.url", SERVICIOS::baseUrl);
        // Timeout de lectura corto para que el IT de timeout no tarde (el valor real es 2 s)
        registro.add("tav.servicios.timeout-lectura", () -> "700ms");
        // Igual para el cargo en el core (el real es 3 s; HU-05)
        registro.add("tav.servicios.core.timeout-lectura-cargo", () -> "1s");
        // Sin scheduling en los IT (HU-08): el job se llama a mano, a través del proxy de ShedLock
        registro.add("tav.caducidad.habilitada", () -> "false");
    }

    @TestConfiguration
    public static class RelojConfig {
        @Bean
        @Primary
        public RelojDePrueba relojDePrueba() {
            return new RelojDePrueba(AHORA);
        }
    }

    @Autowired protected TestRestTemplate http;
    @Autowired protected JwtInterno jwt;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected RelojDePrueba reloj;
    @Autowired protected Clock clock;

    @BeforeEach
    protected void reiniciar() {
        reloj.fijar(AHORA);
        jdbc.update("delete from firma");
        jdbc.update("delete from historial_estado");
        jdbc.update("delete from operacion");
        SERVICIOS.resetAll();
        stubsDelContrato();
    }

    /** Respuestas de los servicios reales según readme §2.2 y la semilla (HU-11, HU-12a). */
    protected void stubsDelContrato() {
        SERVICIOS.stubFor(get(urlPathMatching("/dias-habiles/.*")).atPriority(10)
                .willReturn(okJson("{\"fecha\":\"2026-12-15\",\"habil\":true,\"motivo\":null}")));
        banco("101", "Banco Austral", true, "{\"servicio\":\"LBTR\",\"habilitado\":true},{\"servicio\":\"TEF\",\"habilitado\":true}");
        banco("102", "Banco Cordillera", true, "{\"servicio\":\"LBTR\",\"habilitado\":true},{\"servicio\":\"TEF\",\"habilitado\":true}");
        banco("105", "Banco Patagonia Norte", true, "{\"servicio\":\"TEF\",\"habilitado\":true}");
        banco("106", "Banco Andino", true, "{\"servicio\":\"LBTR\",\"habilitado\":false},{\"servicio\":\"TEF\",\"habilitado\":true}");
        banco("107", "Banco Boreal", false, "{\"servicio\":\"LBTR\",\"habilitado\":true},{\"servicio\":\"TEF\",\"habilitado\":true}");
        SERVICIOS.stubFor(get(urlPathMatching("/bancos/[0-9]{3}")).atPriority(10).willReturn(aResponse().withStatus(404)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":404,\"codigo\":\"BANCO_NO_ENCONTRADO\"}")));
        SERVICIOS.stubFor(get(urlEqualTo("/cuentas?rutTitular=76123456-0")).willReturn(okJson("""
                [{"numero":"0011223344","moneda":"CLP","saldo":2000000000,"estado":"ACTIVA"},
                 {"numero":"0011223345","moneda":"CLP","saldo":1000000,"estado":"ACTIVA"},
                 {"numero":"0011223346","moneda":"CLP","saldo":500000000,"estado":"BLOQUEADA"},
                 {"numero":"0011223347","moneda":"CLP","saldo":500000000,"estado":"ACTIVA"}]""")));
        SERVICIOS.stubFor(get(urlEqualTo("/cuentas?rutTitular=77654321-7")).willReturn(okJson("""
                [{"numero":"0022334455","moneda":"CLP","saldo":300000000,"estado":"ACTIVA"}]""")));
    }

    protected void banco(String codigo, String nombre, boolean vigente, String servicios) {
        SERVICIOS.stubFor(get(urlPathEqualTo("/bancos/" + codigo)).atPriority(1).willReturn(okJson(
                "{\"codigo\":\"%s\",\"nombre\":\"%s\",\"rut\":\"97000000-0\",\"vigente\":%s,\"servicios\":[%s]}"
                        .formatted(codigo, nombre, vigente, servicios))));
    }

    protected static ContextoUsuario ana() {
        return new ContextoUsuario(ANA, "12345678-5", LOS_ROBLES, "76123456-0", "DELEGADO",
                Set.of("REGISTRAR", "LIBERAR", "CONSULTAR", "ANULAR"));
    }

    protected static ContextoUsuario bruno() {
        return new ContextoUsuario(BRUNO, "13579246-2", LOS_ROBLES, "76123456-0", "APODERADO",
                Set.of("FIRMAR", "CONSULTAR"));
    }

    protected static ContextoUsuario carla() {
        return new ContextoUsuario(CARLA, "15975346-8", LOS_ROBLES, "76123456-0", "APODERADO",
                Set.of("FIRMAR", "LIBERAR", "CONSULTAR"));
    }

    protected static ContextoUsuario diego() {
        return new ContextoUsuario(DIEGO, "16482937-5", LOS_ROBLES, "76123456-0", "APODERADO",
                Set.of("FIRMAR", "CONSULTAR"));
    }

    /** Apoderado con FIRMAR pero sin grupos de poderes en la cuenta 0011223344 (SIN_PODERES). */
    protected static ContextoUsuario felipe() {
        return new ContextoUsuario(FELIPE, "9876543-3", LOS_ROBLES, "76123456-0", "APODERADO", Set.of("FIRMAR"));
    }

    protected static ContextoUsuario elenaEnPacifico() {
        return new ContextoUsuario(ELENA, "18765432-7", PACIFICO, "77654321-7", "DELEGADO",
                Set.of("REGISTRAR", "CONSULTAR"));
    }

    protected static ContextoUsuario elenaEnLosRobles() {
        return new ContextoUsuario(ELENA, "18765432-7", LOS_ROBLES, "76123456-0", "APODERADO", Set.of("FIRMAR"));
    }

    protected String token(ContextoUsuario contexto) {
        return jwt.firmar(contexto);
    }

    /** Cuerpo feliz del Gherkin, con un campo reemplazado (valor JSON literal) o quitado (null). */
    protected static String cuerpo(Map<String, String> cambios) {
        var campos = new java.util.LinkedHashMap<String, String>();
        campos.put("cuentaCargo", "\"0011223344\"");
        campos.put("rutBeneficiario", "\"76543210-3\"");
        campos.put("nombreBeneficiario", "\"Servicios Andes SpA\"");
        campos.put("bancoAbonoCodigo", "\"102\"");
        campos.put("cuentaAbono", "\"987654321\"");
        campos.put("monto", "120000000");
        campos.put("fechaCurse", "\"2026-12-15\"");
        campos.put("glosa", "\"Pago proveedor\"");
        cambios.forEach((k, v) -> {
            if (v == null) {
                campos.remove(k);
            } else {
                campos.put(k, v);
            }
        });
        var sb = new StringBuilder("{");
        campos.forEach((k, v) -> sb.append(sb.length() > 1 ? "," : "").append('"').append(k).append("\":").append(v));
        return sb.append('}').toString();
    }

    protected static String feliz() {
        return cuerpo(Map.of());
    }

    protected ResponseEntity<String> registrar(String cuerpoJson, String token) {
        return llamar(HttpMethod.POST, cuerpoJson, token, null);
    }

    protected ResponseEntity<String> llamar(HttpMethod metodo, String cuerpoJson, String token, String correlationId) {
        var cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            cabeceras.setBearerAuth(token);
        }
        if (correlationId != null) {
            cabeceras.set("X-Correlation-Id", correlationId);
        }
        return http.exchange("/operaciones", metodo, new HttpEntity<>(cuerpoJson, cabeceras), String.class);
    }

    /** Inserta una operación de la cuenta 0011223344 (o de Pacífico) directamente en la base. */
    protected UUID operacion(UUID empresa, long monto, String estado, java.time.LocalDate fechaCurse) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into operacion (id, empresa_id, rut_empresa, cuenta_cargo, rut_beneficiario, nombre_beneficiario,
                  banco_abono_codigo, banco_abono_nombre, cuenta_abono, monto, fecha_curse, estado, usuario_registro_id,
                  creado_en, actualizado_en)
                values (?, ?, ?, ?, '76543210-3', 'Servicios Andes SpA', '102', 'Banco Cordillera', '987654321', ?, ?, ?,
                  ?, now(), now())""", id, empresa, empresa.equals(PACIFICO) ? "77654321-7" : "76123456-0",
                empresa.equals(PACIFICO) ? "0022334455" : "0011223344", monto, fechaCurse, estado, ANA);
        return id;
    }

    protected UUID operacion(long monto) {
        return operacion(LOS_ROBLES, monto, "REGISTRADA", java.time.LocalDate.of(2026, 12, 15));
    }

    /**
     * sim-firmas-poderes (readme §2.2): respuesta para un firmante y unas firmas previas exactas (JSON de la lista).
     * {@code grupo} null = rechazo.
     */
    protected void poderes(String rutFirmante, String previos, String resultado, String grupo) {
        SERVICIOS.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/poderes/evaluar-firma"))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath("$.rutFirmante",
                        com.github.tomakehurst.wiremock.client.WireMock.equalTo(rutFirmante)))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath("$.firmantesPrevios",
                        com.github.tomakehurst.wiremock.client.WireMock.equalToJson(previos)))
                .willReturn(okJson("{\"resultado\":\"%s\",\"grupo\":%s}".formatted(resultado,
                        grupo == null ? "null" : "\"" + grupo + "\""))));
    }

    /** Llamadas recibidas por el simulador de poderes. */
    protected int llamadasAPoderes() {
        return SERVICIOS.findAll(com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor(
                urlEqualTo("/poderes/evaluar-firma"))).size();
    }

    protected ResponseEntity<String> firmarLote(String token, UUID... ids) {
        var lista = new StringBuilder();
        for (UUID id : ids) {
            lista.append(lista.isEmpty() ? "" : ",").append('"').append(id).append('"');
        }
        return enviar(HttpMethod.POST, "/operaciones/firmas", "{\"operacionIds\":[" + lista + "]}", token);
    }

    protected ResponseEntity<String> enviar(HttpMethod metodo, String ruta, String cuerpoJson, String token) {
        var cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            cabeceras.setBearerAuth(token);
        }
        return http.exchange(ruta, metodo, new HttpEntity<>(cuerpoJson, cabeceras), String.class);
    }

    protected int operaciones() {
        return jdbc.queryForObject("select count(*) from operacion", Integer.class);
    }

    // ---------- Liberación (HU-05) ----------

    public static final java.time.LocalDate HOY = AHORA.toLocalDate();

    /** Operación FIRMADA (Gerencia General, versión 1) de Los Robles en la cuenta dada. */
    protected UUID firmada(String cuenta, long monto, java.time.LocalDate fechaCurse) {
        UUID id = operacion(LOS_ROBLES, monto, "FIRMADA", fechaCurse);
        jdbc.update("update operacion set cuenta_cargo = ?, version = 1, grupo_firma_completa = 'Gerencia General' "
                + "where id = ?", cuenta, id);
        return id;
    }

    protected ResponseEntity<String> liberarLote(String token, UUID... ids) {
        var lista = new StringBuilder();
        for (UUID id : ids) {
            lista.append(lista.isEmpty() ? "" : ",").append('"').append(id).append('"');
        }
        return enviar(HttpMethod.POST, "/operaciones/liberaciones", "{\"operacionIds\":[" + lista + "]}", token);
    }

    protected ResponseEntity<String> bandejaLiberacion(String token) {
        return enviar(HttpMethod.GET, "/operaciones/bandeja-liberacion", null, token);
    }

    /** sim-core-cuentas, POST /cargos para una cuenta (readme §2.2). */
    protected void cargo(String cuenta, com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder respuesta) {
        SERVICIOS.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo("/cargos"))
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath("$.cuenta",
                        com.github.tomakehurst.wiremock.client.WireMock.equalTo(cuenta)))
                .willReturn(respuesta));
    }

    /** Cargo con resultado 200 del contrato: OK, SALDO_INSUFICIENTE o CUENTA_BLOQUEADA. */
    protected void cargo(String cuenta, String resultado) {
        cargo(cuenta, okJson("{\"idOperacion\":\"x\",\"resultado\":\"%s\",\"saldoResultante\":1}"
                .formatted(resultado)));
    }

    /** POST /cargos/{id}/reversa con un resultado (REVERSADA o NO_APLICA) para cualquier operación. */
    protected void reversa(com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder respuesta) {
        SERVICIOS.stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlPathMatching("/cargos/.+/reversa"))
                .willReturn(respuesta));
    }

    protected int llamadasACargos() {
        return SERVICIOS.findAll(com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor(
                urlEqualTo("/cargos"))).size();
    }

    protected int llamadasAReversa() {
        return SERVICIOS.findAll(com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor(
                urlPathMatching("/cargos/.+/reversa"))).size();
    }

    /**
     * Para los IT de las semillas (perfil local): borra los datos y vuelve a ejecutar los scripts reales de
     * {@code db/seed}. El contexto con el perfil local queda en la caché de Spring y otros IT borran las tablas entre
     * medio, así que no se puede depender de lo que dejó Flyway al arrancar ni del orden de las clases.
     */
    protected void recargarSemillas() {
        jdbc.update("delete from firma");
        jdbc.update("delete from historial_estado");
        jdbc.update("delete from operacion");
        jdbc.execute((java.sql.Connection conexion) -> {
            for (String script : java.util.List.of("db/seed/V1000__semilla_operaciones.sql",
                    "db/seed/V1001__semilla_liberacion.sql")) {
                org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(conexion,
                        new org.springframework.core.io.ClassPathResource(script));
            }
            return null;
        });
    }
}
