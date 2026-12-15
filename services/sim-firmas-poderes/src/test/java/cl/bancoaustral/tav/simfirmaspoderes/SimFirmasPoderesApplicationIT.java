package cl.bancoaustral.tav.simfirmaspoderes;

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
class SimFirmasPoderesApplicationIT {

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
        registro.add("spring.datasource.username", () -> "poderes");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> "secreto-jwt-interno-solo-para-tests-32b");
    }

    @Autowired
    Flyway flyway;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    TestRestTemplate http;

    @Test
    void flywayMigraConElUsuarioDelServicioEnSuSchema() {
        assertThat(flyway.info().applied()).isNotEmpty();
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("poderes");
        assertThat(jdbc.queryForList(
                        "select table_schema from information_schema.tables where table_name = 'flyway_schema_history'",
                        String.class))
                .containsExactly("poderes");
    }

    /** T12 de la spec HU-12b: sin el perfil local/demo, V2 crea las tablas pero no se carga la semilla. */
    @Test
    void sinPerfilLocalNoHaySemilla() {
        assertThat(jdbc.queryForObject("select count(*) from grupo_poder", Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from grupo_miembro", Long.class)).isZero();
    }

    @Test
    void noPuedeLeerOtroSchemaNiCrearEnPublic() {
        assertThatThrownBy(() -> jdbc.queryForObject("select count(*) from usuarios.flyway_schema_history", Long.class))
                .rootCause().hasMessageContaining("permission denied for schema usuarios");
        assertThatThrownBy(() -> jdbc.execute("create table public.intruso (id int)"))
                .rootCause().hasMessageContaining("permission denied for schema public");
    }

    @Test
    void sinTokenInternoResponde401() {
        var respuesta = http.getForEntity("/cualquier-ruta", String.class);
        assertThat(respuesta.getStatusCode().value()).isEqualTo(401);
        assertThat(respuesta.getBody()).contains("TOKEN_INTERNO_INVALIDO");
    }

    @Test
    void healthRespondeUp() {
        var respuesta = http.getForObject("/actuator/health", String.class);
        assertThat(respuesta).contains("\"status\":\"UP\"");
    }
}
