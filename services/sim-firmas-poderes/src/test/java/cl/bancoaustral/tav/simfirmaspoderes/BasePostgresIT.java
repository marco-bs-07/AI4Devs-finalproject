package cl.bancoaustral.tav.simfirmaspoderes;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.comun.seguridad.JwtInterno;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Base de los IT de HU-12b: PostgreSQL compartido (db/init real), perfil local (semilla de poderes) y helpers para
 * llamar con JWT interno.
 */
@ActiveProfiles("local")
public abstract class BasePostgresIT {

    protected static final String SECRETO = "secreto-jwt-interno-solo-para-tests-32b";
    static final String CLAVE = "clave-solo-test";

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
        registro.add("spring.datasource.username", () -> "poderes");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> SECRETO);
    }

    @Autowired protected TestRestTemplate http;
    @Autowired protected JwtInterno jwt;
    @Autowired protected JdbcTemplate jdbc;

    /** Carla, apoderada de Los Robles con FIRMAR: el contexto típico con el que ms-operaciones llamará (HU-04). */
    protected static ContextoUsuario carla() {
        return new ContextoUsuario(UUID.fromString("a0000000-0000-4000-8000-000000000003"), "15975346-8",
                UUID.fromString("e0000000-0000-4000-8000-000000000001"), "76123456-0", "APODERADO",
                Set.of("FIRMAR", "LIBERAR", "CONSULTAR"));
    }

    protected String tokenDeUsuario() {
        return jwt.firmar(carla());
    }

    protected <T> ResponseEntity<T> get(String ruta, String token, Class<T> tipo) {
        return http.exchange(ruta, HttpMethod.GET, new HttpEntity<>(cabeceras(token)), tipo);
    }

    protected <T> ResponseEntity<T> post(String ruta, String cuerpoJson, String token, Class<T> tipo) {
        return http.exchange(ruta, HttpMethod.POST, new HttpEntity<>(cuerpoJson, cabeceras(token)), tipo);
    }

    protected int filas(String tabla) {
        return jdbc.queryForObject("select count(*) from " + tabla, Integer.class);
    }

    private static HttpHeaders cabeceras(String token) {
        var cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            cabeceras.setBearerAuth(token);
        }
        return cabeceras;
    }
}
