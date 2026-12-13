package cl.bancoaustral.tav.simfirmaspoderes;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Scaffold: el contexto levanta, Flyway migra el schema propio y el health responde UP. */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SimFirmasPoderesApplicationIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    Flyway flyway;

    @Autowired
    TestRestTemplate http;

    @Test
    void migraElSchemaPropio() {
        assertThat(flyway.info().applied()).isNotEmpty();
        assertThat(flyway.getConfiguration().getSchemas()).containsExactly("poderes");
    }

    @Test
    void healthRespondeUp() {
        var respuesta = http.getForObject("/actuator/health", String.class);
        assertThat(respuesta).contains("\"status\":\"UP\"");
    }
}
