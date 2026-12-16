package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.comun.seguridad.JwtInterno;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/** HU-01: autenticación y empresas contra PostgreSQL real con db/init, migraciones y semilla (perfil local). */
@Testcontainers
@ActiveProfiles("local")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UsuariosControllerIT {

    static final String CLAVE = "clave-solo-test";
    static final UUID ANA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    static final UUID ELENA = UUID.fromString("a0000000-0000-4000-8000-000000000005");
    static final UUID BRUNO = UUID.fromString("a0000000-0000-4000-8000-000000000002");

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17.12-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../db/init/01-schemas.sh", 0755),
                    "/docker-entrypoint-initdb.d/01-schemas.sh")
            .withEnv(Map.of("DB_PASSWORD_USUARIOS", CLAVE, "DB_PASSWORD_OPERACIONES", CLAVE,
                    "DB_PASSWORD_FERIADOS", CLAVE, "DB_PASSWORD_BANCOS", CLAVE, "DB_PASSWORD_PODERES", CLAVE,
                    "DB_PASSWORD_CORE", CLAVE));

    @DynamicPropertySource
    static void baseDeDatos(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", postgres::getJdbcUrl);
        registro.add("spring.datasource.username", () -> "usuarios");
        registro.add("spring.datasource.password", () -> CLAVE);
        registro.add("tav.seguridad.jwt-interno.secreto", () -> "secreto-jwt-interno-solo-para-tests-32b");
        registro.add("tav.totp.clave-cifrado", () -> "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");
    }

    @Autowired TestRestTemplate http;
    @Autowired JwtInterno jwt;
    @Autowired JdbcTemplate jdbc;

    HttpHeaders conToken(String token) {
        var h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            h.setBearerAuth(token);
        }
        return h;
    }

    String tokenDe(UUID usuario, String rut) {
        return jwt.firmar(new ContextoUsuario(usuario, rut, null, null, null, Set.of()));
    }

    /** Los tests comparten la BD del contenedor: cada uno deshace lo que cambió de la semilla. */
    @AfterEach
    void restaurarSemilla() {
        jdbc.update("delete from usuario_empresa where empresa_id = 'e0000000-0000-4000-8000-0000000000aa'");
        jdbc.update("delete from empresa where id = 'e0000000-0000-4000-8000-0000000000aa'");
        jdbc.update("delete from usuario where rut = '10000004-0'");
        jdbc.update("update usuario_empresa set activo = true where id = 'b0000000-0000-4000-8000-000000000002'");
        jdbc.update("update usuario set activo = true where id = 'a0000000-0000-4000-8000-000000000006'");
    }

    ResponseEntity<JsonNode> autenticar(String cuerpoJson) {
        return http.exchange("/usuarios/autenticar", HttpMethod.POST,
                new HttpEntity<>(cuerpoJson, conToken(jwt.firmarDeServicio())), JsonNode.class);
    }

    ResponseEntity<JsonNode> empresas(UUID id, String token) {
        return http.exchange("/usuarios/" + id + "/empresas", HttpMethod.GET,
                new HttpEntity<>(conToken(token)), JsonNode.class);
    }

    // --- autenticar ---

    @Test
    void autenticaAAnaConRutConPuntos() {
        var r = autenticar("{\"rut\":\"12.345.678-5\",\"password\":\"Austral2026!\"}");

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody().get("id").asText()).isEqualTo(ANA.toString());
        assertThat(r.getBody().get("rut").asText()).isEqualTo("12345678-5");
        assertThat(r.getBody().get("nombre").asText()).isEqualTo("Ana Delegada");
    }

    @Test
    void claveErroneaEInexistenteDanElMismo401() {
        var erronea = autenticar("{\"rut\":\"12345678-5\",\"password\":\"otra\"}");
        var inexistente = autenticar("{\"rut\":\"11.111.111-1\",\"password\":\"Austral2026!\"}");

        for (var r : new ResponseEntity[] {erronea, inexistente}) {
            assertThat(r.getStatusCode().value()).isEqualTo(401);
            assertThat(((JsonNode) r.getBody()).get("codigo").asText()).isEqualTo("CREDENCIALES_INVALIDAS");
            assertThat(r.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        }
    }

    @Test
    void usuarioInactivoNoPuedeEntrar() {
        jdbc.update("""
                insert into usuario (id, rut, nombre, email, password_hash, activo)
                select gen_random_uuid(), '10000004-0', 'Inactivo', 'x@x.example', password_hash, false
                from usuario where rut = '12345678-5'""");

        var r = autenticar("{\"rut\":\"10.000.004-0\",\"password\":\"Austral2026!\"}");

        assertThat(r.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void validaRutPasswordYCuerpo() {
        var rutInvalido = autenticar("{\"rut\":\"12.345.678-9\",\"password\":\"x\"}");
        assertThat(rutInvalido.getStatusCode().value()).isEqualTo(400);
        assertThat(rutInvalido.getBody().get("errores").get(0).get("campo").asText()).isEqualTo("rut");
        assertThat(rutInvalido.getBody().get("errores").get(0).get("codigo").asText()).isEqualTo("RUT_INVALIDO");

        var vacia = autenticar("{\"rut\":\"12345678-5\",\"password\":\"\"}");
        assertThat(vacia.getStatusCode().value()).isEqualTo(400);
        assertThat(vacia.getBody().get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");

        var larga = autenticar("{\"rut\":\"12345678-5\",\"password\":\"" + "ñ".repeat(37) + "\"}");
        assertThat(larga.getStatusCode().value()).isEqualTo(400);
        assertThat(larga.getBody().get("errores").get(0).get("campo").asText()).isEqualTo("password");

        var rota = autenticar("{no es json");
        assertThat(rota.getStatusCode().value()).isEqualTo(400);
        assertThat(rota.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void sinTokenInternoNoSePuedeAutenticar() {
        var r = http.exchange("/usuarios/autenticar", HttpMethod.POST,
                new HttpEntity<>("{\"rut\":\"12345678-5\",\"password\":\"Austral2026!\"}", conToken(null)),
                JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("TOKEN_INTERNO_INVALIDO");
    }

    // --- empresas ---

    @Test
    void empresasDeAnaConTipoYFuncionalidades() {
        var r = empresas(ANA, tokenDe(ANA, "12345678-5"));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).hasSize(1);
        var losRobles = r.getBody().get(0);
        assertThat(losRobles.get("razonSocial").asText()).isEqualTo("Inversiones Los Robles SpA");
        assertThat(losRobles.get("tipo").asText()).isEqualTo("DELEGADO");
        assertThat(losRobles.get("funcionalidades").toString())
                .isEqualTo("[\"ANULAR\",\"CONSULTAR\",\"LIBERAR\",\"REGISTRAR\"]");
    }

    @Test
    void elenaTieneDosEmpresasYLaPrimeraEsComercialPacifico() {
        var r = empresas(ELENA, tokenDe(ELENA, "18765432-7"));

        assertThat(r.getBody()).hasSize(2);
        assertThat(r.getBody().get(0).get("razonSocial").asText()).isEqualTo("Comercial Pacífico Ltda.");
        assertThat(r.getBody().get(0).get("tipo").asText()).isEqualTo("DELEGADO");
        assertThat(r.getBody().get(1).get("tipo").asText()).isEqualTo("APODERADO");
    }

    @Test
    void excluyeEmpresasInactivasYRelacionesInactivas() {
        jdbc.update("insert into empresa (id, rut, razon_social, activa) values "
                + "('e0000000-0000-4000-8000-0000000000aa', '10000013-K', 'AAA Inactiva', false)");
        jdbc.update("insert into usuario_empresa (usuario_id, empresa_id, tipo) values "
                + "(?, 'e0000000-0000-4000-8000-0000000000aa', 'APODERADO')", BRUNO);
        jdbc.update("update usuario_empresa set activo = false where id = 'b0000000-0000-4000-8000-000000000002'");

        var r = empresas(BRUNO, tokenDe(BRUNO, "13579246-2"));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).isEmpty();
    }

    @Test
    void noPermiteConsultarEmpresasDeOtroUsuario() {
        var r = empresas(ELENA, tokenDe(ANA, "12345678-5"));

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void tokenDeServicioNoSirveParaEmpresas() {
        var r = empresas(ANA, jwt.firmarDeServicio());

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void tokenDeServicioNoSirveFueraDeAutenticar() {
        var r = http.exchange("/actuator/info", HttpMethod.GET,
                new HttpEntity<>(conToken(jwt.firmarDeServicio())), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void idQueNoEsUuidResponde400() {
        var r = http.exchange("/usuarios/no-es-uuid/empresas", HttpMethod.GET,
                new HttpEntity<>(conToken(tokenDe(ANA, "12345678-5"))), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
    }

    // --- usuarios de la empresa (HU-06) ---

    static final UUID LOS_ROBLES = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    static final UUID PACIFICO = UUID.fromString("e0000000-0000-4000-8000-000000000002");

    String tokenEnEmpresa(UUID usuario, String rut, UUID empresa, Set<String> funcionalidades) {
        return jwt.firmar(new ContextoUsuario(usuario, rut, empresa, "76123456-0", "DELEGADO", funcionalidades));
    }

    ResponseEntity<JsonNode> usuariosDe(String empresa, String token) {
        return http.exchange("/empresas/" + empresa + "/usuarios", HttpMethod.GET,
                new HttpEntity<>(conToken(token)), JsonNode.class);
    }

    @Test
    void usuariosDeLosRoblesConIdRutYNombreOrdenadosPorNombre() {
        var r = usuariosDe(LOS_ROBLES.toString(),
                tokenEnEmpresa(ANA, "12345678-5", LOS_ROBLES, Set.of("REGISTRAR", "CONSULTAR")));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).hasSize(6);
        var ana = r.getBody().get(0);
        assertThat(ana.get("id").asText()).isEqualTo(ANA.toString());
        assertThat(ana.get("rut").asText()).isEqualTo("12345678-5");
        assertThat(ana.get("nombre").asText()).isEqualTo("Ana Delegada");
        // Solo id, rut y nombre: nada de email, hash ni estado
        r.getBody().forEach(u -> assertThat(u.properties()).extracting(java.util.Map.Entry::getKey)
                .containsExactlyInAnyOrder("id", "rut", "nombre"));
    }

    @Test
    void usuariosDePacificoSoloTraeASusUsuarios() {
        var r = usuariosDe(PACIFICO.toString(), tokenEnEmpresa(ELENA, "18765432-7", PACIFICO, Set.of("CONSULTAR")));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody()).hasSize(1);
        assertThat(r.getBody().get(0).get("id").asText()).isEqualTo(ELENA.toString());
    }

    @Test
    void incluyeUsuariosYRelacionesInactivosParaNoPerderLosNombresDelHistorial() {
        jdbc.update("update usuario_empresa set activo = false where id = 'b0000000-0000-4000-8000-000000000002'");
        jdbc.update("update usuario set activo = false where id = 'a0000000-0000-4000-8000-000000000006'");

        var r = usuariosDe(LOS_ROBLES.toString(),
                tokenEnEmpresa(ANA, "12345678-5", LOS_ROBLES, Set.of("CONSULTAR")));

        assertThat(r.getBody()).hasSize(6);
    }

    @Test
    void otraEmpresaQueLaActivaDa403() {
        var r = usuariosDe(PACIFICO.toString(), tokenEnEmpresa(ANA, "12345678-5", LOS_ROBLES, Set.of("CONSULTAR")));

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void sinConsultarDa403() {
        var r = usuariosDe(LOS_ROBLES.toString(), tokenEnEmpresa(ELENA, "18765432-7", LOS_ROBLES, Set.of("FIRMAR")));

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void sinEmpresaActivaDa403() {
        var r = usuariosDe(LOS_ROBLES.toString(), tokenDe(ANA, "12345678-5"));

        assertThat(r.getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void tokenDeServicioNoSirveParaLosUsuariosDeLaEmpresa() {
        var r = usuariosDe(LOS_ROBLES.toString(), jwt.firmarDeServicio());

        assertThat(r.getStatusCode().value()).isEqualTo(403);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void sinTokenDa401() {
        var r = usuariosDe(LOS_ROBLES.toString(), null);

        assertThat(r.getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void empresaQueNoEsUuidDa400() {
        var r = usuariosDe("no-es-uuid", tokenEnEmpresa(ANA, "12345678-5", LOS_ROBLES, Set.of("CONSULTAR")));

        assertThat(r.getStatusCode().value()).isEqualTo(400);
    }

    // --- semilla y trigger ---

    @Test
    void laSemillaCargaSeisUsuariosYDosEmpresas() {
        assertThat(jdbc.queryForObject("select count(*) from usuario", Long.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select count(*) from empresa where activa", Long.class)).isEqualTo(2);
    }

    @Test
    void elTriggerImpideAsignarFirmarAUnDelegado() {
        assertThatThrownBy(() -> jdbc.update("insert into usuario_empresa_funcionalidad values "
                + "('b0000000-0000-4000-8000-000000000001', 'FIRMAR')"))
                .rootCause().hasMessageContaining("FIRMAR solo puede asignarse a un APODERADO");
    }

    @Test
    void elTriggerImpideDegradarADelegadoUnaRelacionConFirmar() {
        assertThatThrownBy(() -> jdbc.update(
                "update usuario_empresa set tipo = 'DELEGADO' where id = 'b0000000-0000-4000-8000-000000000002'"))
                .rootCause().hasMessageContaining("Una relación con FIRMAR debe ser APODERADO");
    }
}
