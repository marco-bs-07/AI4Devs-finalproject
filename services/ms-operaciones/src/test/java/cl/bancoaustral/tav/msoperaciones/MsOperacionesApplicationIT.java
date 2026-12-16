package cl.bancoaustral.tav.msoperaciones;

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
class MsOperacionesApplicationIT {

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
        registro.add("spring.datasource.username", () -> "operaciones");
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
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("operaciones");
        assertThat(jdbc.queryForList(
                        "select table_schema from information_schema.tables where table_name = 'flyway_schema_history'",
                        String.class))
                .containsExactly("operaciones");
    }

    @Test
    void v5CreaLaTablaDeShedLockEnSuSchema() {
        // HU-08: el bloqueo de los jobs; el arranque con ddl-auto validate y el scheduling activo no falla
        assertThat(flyway.info().applied()).extracting(m -> m.getVersion().getVersion()).contains("5");
        assertThat(jdbc.queryForList("select column_name from information_schema.columns where table_schema = "
                + "'operaciones' and table_name = 'shedlock' order by ordinal_position", String.class))
                .containsExactly("name", "lock_until", "locked_at", "locked_by");
    }

    @Autowired
    org.springframework.scheduling.config.ScheduledTaskHolder tareas;

    @Test
    void elJobDeCaducidadQuedaProgramadoALas2330DeChile() {
        // HU-08, E5: sin tav.jobs.habilitados=false, Spring programa el job de verdad (no solo la anotación)
        assertThat(tareas.getScheduledTasks()).extracting(t -> t.getTask())
                .filteredOn(t -> t instanceof org.springframework.scheduling.config.CronTask)
                .map(t -> (org.springframework.scheduling.config.CronTask) t)
                .anySatisfy(t -> {
                    assertThat(t.getExpression()).isEqualTo("0 30 23 * * *");
                    assertThat(t.toString()).contains("CaducidadJob.ejecutar");
                });
    }

    @Test
    void sinPerfilLocalNiDemoNoSeCarganLasSemillas() {
        // HU-04 y HU-05: las semillas de operaciones (V1000, V1001) solo van con local/demo
        assertThat(flyway.info().applied()).extracting(m -> m.getVersion().getVersion()).doesNotContain("1000", "1001");
        assertThat(jdbc.queryForObject("select count(*) from operacion", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from firma", Integer.class)).isZero();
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
