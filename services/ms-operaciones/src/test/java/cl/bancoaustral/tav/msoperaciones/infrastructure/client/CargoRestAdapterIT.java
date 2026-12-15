package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort.ResultadoCargo;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort.ResultadoReversa;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.http.Fault;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Contrato con sim-core-cuentas: POST /cargos y POST /cargos/{id}/reversa (readme §2.2; spec HU-05: T10, C1–C9).
 * En los IT el read timeout del cargo es 1 s (el real, 3 s): las demoras de los stubs se escalan igual.
 */
@ExtendWith(OutputCaptureExtension.class)
class CargoRestAdapterIT extends BaseOperacionesIT {

    private static final UUID OP = UUID.fromString("0c000000-0000-4000-8000-000000000001");

    @Autowired CargoPort core;
    @Autowired ObjectMapper json;

    private void responde(ResponseDefinitionBuilder respuesta) {
        SERVICIOS.stubFor(post(urlEqualTo("/cargos")).willReturn(respuesta));
    }

    private ResultadoCargo cargar() {
        return core.cargar(OP, "0011223344", 30_000_000L);
    }

    /** Adaptador contra una URL arbitraria con connect timeout corto, para los casos en que no hay conexión. */
    private CargoPort coreEn(String url) {
        var fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofMillis(300));
        fabrica.setReadTimeout(Duration.ofSeconds(1));
        return new CargoRestAdapter(new LlamadaRemota("sim-core-cuentas",
                RestClient.builder().baseUrl(url).requestFactory(fabrica).build(), json));
    }

    @Test
    void c8EnviaElCuerpoDelContratoConElMontoEnteroYLaCuentaConCeros() {
        responde(okJson("{\"idOperacion\":\"x\",\"resultado\":\"OK\",\"saldoResultante\":1}"));

        assertThat(core.cargar(OP, "0011223344", 30_000_000L)).isEqualTo(ResultadoCargo.OK);

        SERVICIOS.verify(postRequestedFor(urlEqualTo("/cargos"))
                .withHeader("Content-Type", com.github.tomakehurst.wiremock.client.WireMock.containing(
                        "application/json"))
                .withRequestBody(equalToJson("""
                        {"idOperacion":"0c000000-0000-4000-8000-000000000001","cuenta":"0011223344",
                         "monto":30000000}""")));
    }

    @Test
    void interpretaLosTresResultadosDelContrato() {
        responde(okJson("{\"resultado\":\"OK\",\"saldoResultante\":1}"));
        assertThat(cargar()).isEqualTo(ResultadoCargo.OK);
        responde(okJson("{\"resultado\":\"SALDO_INSUFICIENTE\",\"saldoResultante\":1}"));
        assertThat(cargar()).isEqualTo(ResultadoCargo.SALDO_INSUFICIENTE);
        responde(okJson("{\"resultado\":\"CUENTA_BLOQUEADA\",\"saldoResultante\":1}"));
        assertThat(cargar()).isEqualTo(ResultadoCargo.CUENTA_BLOQUEADA);
    }

    @Test
    void los404Y409ConSuCodigoSonDeterministas() {
        responde(problema(404, "CUENTA_NO_ENCONTRADA"));
        assertThat(cargar()).isEqualTo(ResultadoCargo.CUENTA_NO_ENCONTRADA);
        responde(problema(409, "CARGO_REVERSADO"));
        assertThat(cargar()).isEqualTo(ResultadoCargo.YA_REVERSADO);
        responde(problema(409, "CARGO_INCONSISTENTE"));
        assertThat(cargar()).isEqualTo(ResultadoCargo.INCONSISTENTE);
    }

    @Test
    void lasRespuestasFueraDeContratoSonInciertas() {
        List<ResponseDefinitionBuilder> fueraDeContrato = List.of(
                problema(504, "TIEMPO_EXCEDIDO"),
                aResponse().withStatus(500),
                problema(404, "OTRA_COSA"),
                problema(409, "OTRA_COSA"),
                aResponse().withStatus(404),
                okJson("{\"resultado\":\"APROBADO\"}"),
                okJson("{\"saldoResultante\":1}"),
                aResponse().withStatus(200).withBody("no es json"),
                aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                        .withBody("{\"resultado\":\"OK\"}"));
        for (var respuesta : fueraDeContrato) {
            responde(respuesta);
            assertThat(cargar()).as(respuesta.build().toString()).isEqualTo(ResultadoCargo.INCIERTO);
        }
    }

    @Test
    void c4ConexionCortadaDespuesDeEnviarEsIncierta() {
        responde(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER));
        assertThat(cargar()).isEqualTo(ResultadoCargo.INCIERTO);
        responde(aResponse().withFault(Fault.EMPTY_RESPONSE));
        assertThat(cargar()).isEqualTo(ResultadoCargo.INCIERTO);
    }

    @Test
    void c5UnaDemoraDentroDelTimeoutEsOkYUnaMayorEsIncierta() {
        responde(okJson("{\"resultado\":\"OK\",\"saldoResultante\":1}").withFixedDelay(500));
        assertThat(cargar()).isEqualTo(ResultadoCargo.OK);
        responde(okJson("{\"resultado\":\"OK\",\"saldoResultante\":1}").withFixedDelay(1_500));
        assertThat(cargar()).isEqualTo(ResultadoCargo.INCIERTO);
    }

    @Test
    void c1PuertoCerradoNoEnviado() throws Exception {
        int puerto;
        try (var socket = new ServerSocket(0)) {
            puerto = socket.getLocalPort();
        }
        assertThat(coreEn("http://localhost:" + puerto).cargar(OP, "0011223344", 1L))
                .isEqualTo(ResultadoCargo.NO_ENVIADO);
    }

    @Test
    void c2TimeoutDeConexionNoEnviado() {
        // Dirección no enrutable (RFC 5737): la conexión no se establece (timeout o sin ruta, según la red)
        assertThat(coreEn("http://192.0.2.1:81").cargar(OP, "0011223344", 1L)).isEqualTo(ResultadoCargo.NO_ENVIADO);
    }

    @Test
    void c3HostInexistenteNoEnviado() {
        assertThat(coreEn("http://core-que-no-existe.invalid").cargar(OP, "0011223344", 1L))
                .isEqualTo(ResultadoCargo.NO_ENVIADO);
    }

    @Test
    void c6ResultadosDeLaReversa() {
        String ruta = "/cargos/" + OP + "/reversa";
        SERVICIOS.stubFor(post(urlEqualTo(ruta)).willReturn(okJson(
                "{\"idOperacion\":\"x\",\"resultado\":\"REVERSADA\",\"saldoResultante\":1}")));
        assertThat(core.reversar(OP)).isEqualTo(ResultadoReversa.REVERSADA);
        SERVICIOS.stubFor(post(urlEqualTo(ruta)).willReturn(okJson("{\"resultado\":\"NO_APLICA\"}")));
        assertThat(core.reversar(OP)).isEqualTo(ResultadoReversa.NO_APLICA);

        for (var respuesta : List.of(okJson("{\"resultado\":\"OTRA\"}"), aResponse().withStatus(500),
                aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER),
                okJson("{\"resultado\":\"REVERSADA\"}").withFixedDelay(1_500))) {
            SERVICIOS.stubFor(post(urlEqualTo(ruta)).willReturn(respuesta));
            assertThatThrownBy(() -> core.reversar(OP)).isInstanceOf(ServicioNoDisponibleException.class);
        }
    }

    @Test
    void c7ElCargoYLaReversaPropaganElJwtYElCorrelationIdDeLaPeticion() {
        UUID op = firmada("0011223347", 25_000_000L, HOY);
        cargo("0011223347", okJson("{\"resultado\":\"OK\"}").withFixedDelay(1_500));
        reversa(okJson("{\"resultado\":\"NO_APLICA\"}"));
        String token = token(ana());
        var cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_JSON);
        cabeceras.setBearerAuth(token);
        cabeceras.set("X-Correlation-Id", "corr-liberacion-1");

        http.exchange("/operaciones/liberaciones", HttpMethod.POST,
                new HttpEntity<>("{\"operacionIds\":[\"" + op + "\"]}", cabeceras), String.class);

        SERVICIOS.verify(postRequestedFor(urlEqualTo("/cargos"))
                .withHeader("Authorization", equalTo("Bearer " + token))
                .withHeader("X-Correlation-Id", equalTo("corr-liberacion-1")));
        SERVICIOS.verify(postRequestedFor(urlEqualTo("/cargos/" + op + "/reversa"))
                .withHeader("Authorization", equalTo("Bearer " + token))
                .withHeader("X-Correlation-Id", equalTo("corr-liberacion-1")));
    }

    @Test
    void c9LosLogsLlevanLaCuentaEnmascarada(CapturedOutput salida) {
        responde(aResponse().withStatus(500));
        cargar();
        responde(okJson("{\"resultado\":\"OK\"}").withFixedDelay(1_500));
        cargar();

        assertThat(salida.getAll()).contains("****3344").doesNotContain("0011223344");
    }

    private static ResponseDefinitionBuilder problema(int estado, String codigo) {
        return aResponse().withStatus(estado).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":%d,\"codigo\":\"%s\"}".formatted(estado, codigo));
    }
}
