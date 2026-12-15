package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.comun.seguridad.JwtInterno;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Autowired;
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

/** Base de los IT de HU-10: PostgreSQL real con db/init y un reloj controlable (el TOTP depende de la hora). */
@Import(BaseTotpIT.RelojDeTest.class)
abstract class BaseTotpIT {

    static final String CLAVE = "clave-solo-test";
    static final String CLAVE_TOTP = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    static final UUID ANA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    static final UUID BRUNO = UUID.fromString("a0000000-0000-4000-8000-000000000002");
    static final UUID CARLA = UUID.fromString("a0000000-0000-4000-8000-000000000003");
    static final UUID LOS_ROBLES = UUID.fromString("e0000000-0000-4000-8000-000000000001");

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.12-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../db/init/01-schemas.sh", 0755),
                    "/docker-entrypoint-initdb.d/01-schemas.sh")
            .withEnv(Map.of("DB_PASSWORD_USUARIOS", CLAVE, "DB_PASSWORD_OPERACIONES", CLAVE,
                    "DB_PASSWORD_FERIADOS", CLAVE, "DB_PASSWORD_BANCOS", CLAVE, "DB_PASSWORD_PODERES", CLAVE,
                    "DB_PASSWORD_CORE", CLAVE));

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registro.add("spring.datasource.username", () -> "usuarios");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> "secreto-jwt-interno-solo-para-tests-32b");
        registro.add("tav.totp.clave-cifrado", () -> CLAVE_TOTP);
    }

    /** Reloj que el test mueve a mano. También lo usa JwtInterno, así que los tokens siguen vigentes. */
    static final class RelojManual extends Clock {
        final AtomicReference<Instant> ahora = new AtomicReference<>(Instant.now());

        @Override public ZoneId getZone() { return ZoneId.of("America/Santiago"); }
        @Override public Clock withZone(ZoneId zona) { return this; }
        @Override public Instant instant() { return ahora.get(); }
    }

    @TestConfiguration
    static class RelojDeTest {
        @Bean
        @Primary
        RelojManual relojManual() {
            return new RelojManual();
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired JwtInterno jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired RelojManual reloj;

    String tokenApoderado(UUID usuario) {
        return jwt.firmar(new ContextoUsuario(usuario, "15975346-8", LOS_ROBLES, "76123456-0", "APODERADO",
                Set.of("FIRMAR", "CONSULTAR")));
    }

    String tokenDelegado(UUID usuario) {
        return jwt.firmar(new ContextoUsuario(usuario, "12345678-5", LOS_ROBLES, "76123456-0", "DELEGADO",
                Set.of("REGISTRAR", "CONSULTAR")));
    }

    HttpHeaders cabeceras(String token) {
        var h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            h.setBearerAuth(token);
        }
        return h;
    }

    ResponseEntity<Map> actual(UUID id, String token) {
        return http.exchange("/usuarios/" + id + "/totp/actual", HttpMethod.GET, new HttpEntity<>(cabeceras(token)),
                Map.class);
    }

    ResponseEntity<Map> validarJson(Object id, String json, String token) {
        return http.exchange("/usuarios/" + id + "/totp/validar", HttpMethod.POST,
                new HttpEntity<>(json, cabeceras(token)), Map.class);
    }

    ResponseEntity<Map> validar(UUID id, String codigo, String token) {
        return validarJson(id, "{\"codigo\":\"" + codigo + "\"}", token);
    }
}
