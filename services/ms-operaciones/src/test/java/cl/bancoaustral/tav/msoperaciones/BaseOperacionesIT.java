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
    public static final UUID ELENA = UUID.fromString("a0000000-0000-4000-8000-000000000005");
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
        // Timeout de lectura corto para que el IT de timeout no tarde (el valor real es 2 s)
        registro.add("tav.servicios.timeout-lectura", () -> "700ms");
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
    void reiniciar() {
        reloj.fijar(AHORA);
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

    protected int operaciones() {
        return jdbc.queryForObject("select count(*) from operacion", Integer.class);
    }
}
