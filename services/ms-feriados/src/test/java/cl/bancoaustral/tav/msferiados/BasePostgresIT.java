package cl.bancoaustral.tav.msferiados;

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
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** Base de los IT de HU-11: un PostgreSQL compartido (db/init real) y helpers para llamar con JWT interno. */
public abstract class BasePostgresIT {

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
        registro.add("spring.datasource.username", () -> "feriados");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> "secreto-jwt-interno-solo-para-tests-32b");
        registro.add("spring.jpa.properties.hibernate.generate_statistics", () -> "true");
    }

    @Autowired protected TestRestTemplate http;
    @Autowired protected JwtInterno jwt;

    protected String tokenDeUsuario() {
        return jwt.firmar(new ContextoUsuario(UUID.fromString("a0000000-0000-4000-8000-000000000001"), "12345678-5",
                UUID.fromString("e0000000-0000-4000-8000-000000000001"), "76123456-0", "DELEGADO", Set.of("REGISTRAR")));
    }

    protected <T> ResponseEntity<T> get(String ruta, String token, Class<T> tipo) {
        var cabeceras = new HttpHeaders();
        if (token != null) {
            cabeceras.setBearerAuth(token);
        }
        return http.exchange(ruta, HttpMethod.GET, new HttpEntity<>(cabeceras), tipo);
    }
}
