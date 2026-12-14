package cl.bancoaustral.tav.simcorecuentas;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.comun.seguridad.JwtInterno;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
 * Base de los IT de HU-12a: PostgreSQL compartido (db/init real), perfil local (semilla de cuentas) y helpers
 * para llamar con JWT interno. Antes de cada test se restaura la semilla: los cargos cambian los saldos.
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
        registro.add("spring.datasource.username", () -> "core");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> SECRETO);
    }

    @Autowired protected TestRestTemplate http;
    @Autowired protected JwtInterno jwt;
    @Autowired protected JdbcTemplate jdbc;

    @BeforeEach
    void restaurarSemilla() {
        jdbc.update("delete from movimiento");
        jdbc.update("""
                update cuenta set saldo = case numero
                    when '0011223344' then 2000000000 when '0011223345' then 1000000
                    when '0011223346' then 500000000 when '0011223347' then 500000000
                    when '0022334455' then 300000000 end,
                  estado = case numero when '0011223346' then 'BLOQUEADA' else 'ACTIVA' end
                """);
    }

    protected static ContextoUsuario ana() {
        return new ContextoUsuario(UUID.fromString("a0000000-0000-4000-8000-000000000001"), "12345678-5",
                UUID.fromString("e0000000-0000-4000-8000-000000000001"), "76123456-0", "DELEGADO", Set.of("REGISTRAR", "LIBERAR"));
    }

    protected String tokenDeUsuario() {
        return jwt.firmar(ana());
    }

    protected long saldo(String cuenta) {
        return jdbc.queryForObject("select saldo from cuenta where numero = ?", Long.class, cuenta);
    }

    protected int movimientos(UUID idOperacion) {
        return jdbc.queryForObject("select count(*) from movimiento where id_operacion = ?", Integer.class,
                idOperacion);
    }

    protected <T> ResponseEntity<T> get(String ruta, String token, Class<T> tipo) {
        return http.exchange(ruta, HttpMethod.GET, new HttpEntity<>(cabeceras(token)), tipo);
    }

    protected <T> ResponseEntity<T> post(String ruta, String cuerpoJson, String token, Class<T> tipo) {
        return http.exchange(ruta, HttpMethod.POST, new HttpEntity<>(cuerpoJson, cabeceras(token)), tipo);
    }

    protected static String cargo(UUID idOperacion, String cuenta, Object monto) {
        return "{\"idOperacion\":\"%s\",\"cuenta\":\"%s\",\"monto\":%s}".formatted(idOperacion, cuenta, monto);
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
