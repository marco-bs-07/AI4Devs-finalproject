package cl.bancoaustral.tav.msusuarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/**
 * Scaffold: PostgreSQL con el db/init real (schema y usuario por servicio). El servicio se conecta
 * con su usuario de mínimo privilegio, Flyway migra su schema y no puede tocar otros schemas.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MsUsuariosApplicationIT {

    private static final String CLAVE = "clave-solo-test";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12-alpine")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../../db/init/01-schemas.sh", 0755),
                    "/docker-entrypoint-initdb.d/01-schemas.sh")
            .withEnv(Map.of(
                    "DB_PASSWORD_USUARIOS", CLAVE,
                    "DB_PASSWORD_OPERACIONES", CLAVE,
                    "DB_PASSWORD_FERIADOS", CLAVE,
                    "DB_PASSWORD_BANCOS", CLAVE,
                    "DB_PASSWORD_PODERES", CLAVE,
                    "DB_PASSWORD_CORE", CLAVE));

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", postgres::getJdbcUrl);
        registro.add("spring.datasource.username", () -> "usuarios");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> "secreto-jwt-interno-solo-para-tests-32b");
        registro.add("tav.totp.clave-cifrado", () -> "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
    }

    @Autowired
    Flyway flyway;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TestRestTemplate http;

    @Autowired
    cl.bancoaustral.tav.comun.seguridad.JwtInterno jwt;

    @Autowired
    org.springframework.context.ApplicationContext contexto;

    @Test
    void flywayMigraConElUsuarioDelServicioEnSuSchema() {
        assertThat(flyway.info().applied()).isNotEmpty();
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("usuarios");
        assertThat(jdbc.queryForList(
                        "select table_schema from information_schema.tables where table_name = 'flyway_schema_history'",
                        String.class))
                .containsExactly("usuarios");
    }

    @Test
    void noPuedeLeerOtroSchemaNiCrearEnPublic() {
        assertThatThrownBy(() -> jdbc.queryForObject("select count(*) from core.flyway_schema_history", Long.class))
                .rootCause().hasMessageContaining("permission denied for schema core");
        assertThatThrownBy(() -> jdbc.execute("create table public.intruso (id int)"))
                .rootCause().hasMessageContaining("permission denied for schema public");
    }

    @Test
    void sinTokenInternoResponde401() {
        var respuesta = http.getForEntity("/cualquier-ruta", String.class);
        assertThat(respuesta.getStatusCode().value()).isEqualTo(401);
        assertThat(respuesta.getBody()).contains("TOKEN_INTERNO_INVALIDO");
    }

    /** HU-10: sin perfiles no hay semilla ni aprovisionamiento; validar responde false, nunca 500. */
    @Test
    void sinPerfilesNoHaySemillasYValidarEsFalso() {
        assertThat(contexto.getBeanNamesForType(
                cl.bancoaustral.tav.msusuarios.infrastructure.totp.AprovisionadorSemillas.class)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from usuario where totp_secreto_cifrado is not null",
                Integer.class)).isZero();
        java.util.UUID id = java.util.UUID.randomUUID();
        var cabeceras = new org.springframework.http.HttpHeaders();
        cabeceras.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        cabeceras.setBearerAuth(jwt.firmar(new cl.bancoaustral.tav.comun.seguridad.ContextoUsuario(id, "15975346-8",
                null, null, "APODERADO", java.util.Set.of())));
        var respuesta = http.postForEntity("/usuarios/" + id + "/totp/validar",
                new org.springframework.http.HttpEntity<>("{\"codigo\":\"123456\"}", cabeceras), String.class);

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        assertThat(respuesta.getBody()).contains("\"valido\":false");
    }

    @Test
    void healthRespondeUp() {
        var respuesta = http.getForObject("/actuator/health", String.class);
        assertThat(respuesta).contains("\"status\":\"UP\"");
    }
}
