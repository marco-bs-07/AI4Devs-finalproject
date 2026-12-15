package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msusuarios.application.AprovisionarSemillasUseCase;
import cl.bancoaustral.tav.msusuarios.application.port.out.CifradoPort;
import cl.bancoaustral.tav.msusuarios.domain.Totp;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.ActiveProfiles;

/** HU-10 con PostgreSQL real y los perfiles del compose (local + demo): semillas, actual, validar y seguridad. */
@ActiveProfiles({"local", "demo"})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class TotpControllerIT extends BaseTotpIT {

    /** Inicio de un paso + 10 s: ±1 paso no cruza de paso por accidente durante el test. */
    static final Instant INICIO = Instant.ofEpochSecond(Totp.paso(Instant.now()) * Totp.PERIODO_SEGUNDOS + 10);

    @Autowired CifradoPort cifrado;
    @Autowired AprovisionarSemillasUseCase aprovisionar;

    @BeforeEach
    void reiniciar() {
        reloj.ahora.set(INICIO);
        aprovisionar.ejecutar();
        jdbc.update("update usuario set totp_ultimo_paso = null");
    }

    byte[] semillaDe(UUID usuario) {
        byte[] cifrada = jdbc.queryForObject("select totp_secreto_cifrado from usuario where id = ?", byte[].class,
                usuario);
        return cifrado.descifrar(cifrada, usuario);
    }

    String codigoDe(UUID usuario, long desplazamiento) {
        return Totp.codigo(semillaDe(usuario), Totp.paso(reloj.instant()) + desplazamiento);
    }

    @Test
    void lasSemillasExistenCifradasSoloParaLosApoderados() {
        List<Map<String, Object>> filas = jdbc.queryForList(
                "select id, totp_secreto_cifrado from usuario order by id");

        assertThat(filas).hasSize(6);
        for (var fila : filas) {
            byte[] cifrada = (byte[]) fila.get("totp_secreto_cifrado");
            if (fila.get("id").equals(ANA)) {
                assertThat(cifrada).as("Ana es solo delegada").isNull();
            } else {
                assertThat(cifrada).hasSize(12 + 20 + 16);
                String claro = new String(semillaDe((UUID) fila.get("id")), StandardCharsets.ISO_8859_1);
                assertThat(new String(cifrada, StandardCharsets.ISO_8859_1)).doesNotContain(claro);
            }
        }
    }

    @Test
    void elCodigoMostradoSirveUnaSolaVez() {
        var respuesta = actual(CARLA, tokenApoderado(CARLA));

        assertThat(respuesta.getStatusCode().value()).isEqualTo(200);
        String codigo = (String) respuesta.getBody().get("codigo");
        assertThat(codigo).matches("^[0-9]{6}$").isEqualTo(codigoDe(CARLA, 0));
        assertThat(respuesta.getBody().get("segundosRestantes")).isEqualTo(20);

        assertThat(validar(CARLA, codigo, tokenApoderado(CARLA)).getBody()).containsEntry("valido", true);
        assertThat(jdbc.queryForObject("select totp_ultimo_paso from usuario where id = ?", Long.class, CARLA))
                .isEqualTo(Totp.paso(INICIO));
        assertThat(validar(CARLA, codigo, tokenApoderado(CARLA)).getBody()).containsEntry("valido", false);
    }

    @Test
    void actualNoConsumeElCodigo() {
        actual(CARLA, tokenApoderado(CARLA));
        actual(CARLA, tokenApoderado(CARLA));

        assertThat(jdbc.queryForObject("select totp_ultimo_paso from usuario where id = ?", Long.class, CARLA))
                .isNull();
    }

    @Test
    void ventanaDeUnPasoAntesYDespues() {
        String token = tokenApoderado(CARLA);

        assertThat(validar(CARLA, codigoDe(CARLA, -2), token).getBody()).containsEntry("valido", false);
        assertThat(validar(CARLA, codigoDe(CARLA, 2), token).getBody()).containsEntry("valido", false);
        assertThat(validar(CARLA, codigoDe(CARLA, -1), token).getBody()).containsEntry("valido", true);
        assertThat(validar(CARLA, codigoDe(CARLA, 1), token).getBody()).containsEntry("valido", true);
        assertThat(validar(CARLA, codigoDe(CARLA, 0), token).getBody())
                .as("t ya es anterior al último paso usado (t+1)").containsEntry("valido", false);
    }

    @Test
    void dosValidacionesSimultaneasDelMismoCodigoSoloUnaGana() throws Exception {
        String token = tokenApoderado(CARLA);
        String codigo = codigoDe(CARLA, 0);

        var resultados = enParalelo(() -> validar(CARLA, codigo, token), () -> validar(CARLA, codigo, token));

        assertThat(resultados).filteredOn(v -> v).hasSize(1);
    }

    @Test
    void tYTMasUnoALaVezNuncaQuedanAmbosInvalidos() throws Exception {
        String token = tokenApoderado(CARLA);
        String t = codigoDe(CARLA, 0);
        String siguiente = codigoDe(CARLA, 1);

        var resultados = enParalelo(() -> validar(CARLA, t, token), () -> validar(CARLA, siguiente, token));

        assertThat(resultados).contains(true);
    }

    @SafeVarargs
    private List<Boolean> enParalelo(Callable<org.springframework.http.ResponseEntity<Map>>... llamadas)
            throws Exception {
        var salida = new CountDownLatch(1);
        try (var hilos = Executors.newFixedThreadPool(llamadas.length)) {
            var futuros = java.util.Arrays.stream(llamadas).map(c -> hilos.submit(() -> {
                salida.await();
                return (Boolean) c.call().getBody().get("valido");
            })).toList();
            salida.countDown();
            var r = new java.util.ArrayList<Boolean>();
            for (var f : futuros) {
                r.add(f.get());
            }
            return r;
        }
    }

    @Test
    void laSemillaDeOtroUsuarioNoSirve() {
        byte[] deCarla = jdbc.queryForObject("select totp_secreto_cifrado from usuario where id = ?", byte[].class,
                CARLA);
        String codigoCarla = codigoDe(CARLA, 0);
        jdbc.update("update usuario set totp_secreto_cifrado = ? where id = ?", deCarla, BRUNO);

        assertThat(validar(BRUNO, codigoCarla, tokenApoderado(BRUNO)).getBody()).containsEntry("valido", false);
        assertThat(actual(BRUNO, tokenApoderado(BRUNO)).getStatusCode().value()).isEqualTo(409);
        assertThat(aprovisionar.ejecutar()).as("la semilla ilegible se regenera").isEqualTo(1);
    }

    @Test
    void losInactivosNoRecibenSemillaNiToken() {
        try {
            jdbc.update("update usuario set activo = false, totp_secreto_cifrado = null where id = ?", BRUNO);

            assertThat(aprovisionar.ejecutar()).isZero();
            assertThat(jdbc.queryForObject("select totp_secreto_cifrado from usuario where id = ?", byte[].class,
                    BRUNO)).isNull();
            assertError(actual(BRUNO, tokenApoderado(BRUNO)), 409, "TOTP_NO_CONFIGURADO");

            // Con semilla pero inactivo: validar es falso y actual no da el código
            jdbc.update("update usuario set activo = true where id = ?", BRUNO);
            aprovisionar.ejecutar();
            String codigo = codigoDe(BRUNO, 0);
            jdbc.update("update usuario set activo = false where id = ?", BRUNO);
            assertThat(validar(BRUNO, codigo, tokenApoderado(BRUNO)).getBody()).containsEntry("valido", false);
            assertError(actual(BRUNO, tokenApoderado(BRUNO)), 409, "TOTP_NO_CONFIGURADO");
        } finally {
            jdbc.update("update usuario set activo = true where id = ?", BRUNO);
        }
    }

    @Test
    void relacionOEmpresaInactivaNoCuentaComoApoderado() {
        UUID relacionBruno = UUID.fromString("b0000000-0000-4000-8000-000000000002");
        try {
            jdbc.update("update usuario_empresa set activo = false where id = ?", relacionBruno);
            jdbc.update("update usuario set totp_secreto_cifrado = null where id = ?", BRUNO);
            assertThat(aprovisionar.ejecutar()).as("relación inactiva").isZero();

            jdbc.update("update usuario_empresa set activo = true where id = ?", relacionBruno);
            jdbc.update("update empresa set activa = false where id = ?", LOS_ROBLES);
            assertThat(aprovisionar.ejecutar()).as("empresa inactiva").isZero();
            assertThat(jdbc.queryForObject("select totp_secreto_cifrado from usuario where id = ?", byte[].class,
                    BRUNO)).isNull();
        } finally {
            jdbc.update("update usuario_empresa set activo = true where id = ?", relacionBruno);
            jdbc.update("update empresa set activa = true where id = ?", LOS_ROBLES);
            aprovisionar.ejecutar();
        }
    }

    @Test
    void dosAprovisionamientosDanSemillasDistintas() {
        jdbc.update("update usuario set totp_secreto_cifrado = null where id = ?", CARLA);
        aprovisionar.ejecutar();
        byte[] primera = semillaDe(CARLA);
        byte[] cifradaPrimera = jdbc.queryForObject("select totp_secreto_cifrado from usuario where id = ?",
                byte[].class, CARLA);

        jdbc.update("update usuario set totp_secreto_cifrado = null where id = ?", CARLA);
        aprovisionar.ejecutar();

        assertThat(semillaDe(CARLA)).hasSize(20).isNotEqualTo(primera);
        assertThat(jdbc.queryForObject("select totp_secreto_cifrado from usuario where id = ?", byte[].class, CARLA))
                .isNotEqualTo(cifradaPrimera);
    }

    @Test
    void otroIdEs403() {
        assertError(actual(BRUNO, tokenApoderado(CARLA)), 403, "ACCESO_DENEGADO");
        assertError(validar(BRUNO, "123456", tokenApoderado(CARLA)), 403, "ACCESO_DENEGADO");
    }

    @Test
    void actualConDelegadoEs403YValidarNo() {
        assertError(actual(ANA, tokenDelegado(ANA)), 403, "ACCESO_DENEGADO");
        assertError(actual(CARLA, tokenDelegado(CARLA)), 403, "ACCESO_DENEGADO");
        assertThat(validar(ANA, "123456", tokenDelegado(ANA)).getBody()).as("Ana no tiene semilla")
                .containsEntry("valido", false);
    }

    @Test
    void sinTokenEs401YTokenDeServicioEs403() {
        assertThat(actual(CARLA, null).getStatusCode().value()).isEqualTo(401);
        assertThat(validar(CARLA, "123456", null).getStatusCode().value()).isEqualTo(401);
        assertThat(actual(CARLA, jwt.firmarDeServicio()).getStatusCode().value()).isEqualTo(403);
        assertThat(validar(CARLA, "123456", jwt.firmarDeServicio()).getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void usuarioInexistente() {
        UUID nadie = UUID.randomUUID();

        assertError(actual(nadie, tokenApoderado(nadie)), 409, "TOTP_NO_CONFIGURADO");
        assertThat(validar(nadie, "123456", tokenApoderado(nadie)).getBody()).containsEntry("valido", false);
    }

    @Test
    void idQueNoEsUuidEs400() {
        assertThat(validarJson("no-uuid", "{\"codigo\":\"123456\"}", tokenApoderado(CARLA)).getStatusCode().value())
                .isEqualTo(400);
        assertThat(http.exchange("/usuarios/no-uuid/totp/actual", org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(cabeceras(tokenApoderado(CARLA))), Map.class)
                .getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void ceroCeroCeroEsUnFormatoValido() {
        var r = validar(CARLA, "000000", tokenApoderado(CARLA));

        assertThat(r.getStatusCode().value()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"12345", "1234567", "12a456", " 12345", "12345 ", "０１２３４５"})
    void formatoInvalidoEs400(String codigo) {
        var r = validarJson(CARLA, "{\"codigo\":\"" + codigo + "\"}", tokenApoderado(CARLA));

        assertError(r, 400, "SOLICITUD_INVALIDA");
        assertThat(r.getBody().get("errores").toString()).contains("codigo").contains("VALOR_INVALIDO");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"codigo\":\"\"}", "{\"codigo\":null}"})
    void codigoAusenteOVacioEsObligatorio(String json) {
        var r = validarJson(CARLA, json, tokenApoderado(CARLA));

        assertError(r, 400, "SOLICITUD_INVALIDA");
        assertThat(r.getBody().get("errores").toString()).contains("codigo").contains("OBLIGATORIO");
    }

    @Test
    void losLogsNoMuestranElCodigo(CapturedOutput salida) {
        String codigo = (String) actual(CARLA, tokenApoderado(CARLA)).getBody().get("codigo");
        validar(CARLA, codigo, tokenApoderado(CARLA));
        validar(CARLA, codigo, tokenApoderado(CARLA));

        assertThat(salida.getAll()).contains("Validación TOTP usuarioId=" + CARLA + " valido=true");
        // Toda la salida: el código no aparece como token aislado (sin dígitos ni hex alrededor, para no confundirlo
        // con timestamps, puertos o UUID)
        assertThat(salida.getAll()).doesNotContainPattern("(?<![0-9A-Fa-f])" + codigo + "(?![0-9A-Fa-f])");
    }

    private static void assertError(org.springframework.http.ResponseEntity<Map> r, int status, String codigo) {
        assertThat(r.getStatusCode().value()).isEqualTo(status);
        assertThat(r.getBody()).containsEntry("codigo", codigo);
    }
}
