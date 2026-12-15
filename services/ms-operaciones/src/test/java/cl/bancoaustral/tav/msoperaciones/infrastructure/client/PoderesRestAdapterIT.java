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
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.domain.EvaluacionPoderes;
import cl.bancoaustral.tav.msoperaciones.domain.ResultadoEvaluacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

/** Contrato con sim-firmas-poderes, POST /poderes/evaluar-firma (readme §2.2; spec HU-04: T8 y T21). */
class PoderesRestAdapterIT extends BaseOperacionesIT {

    @Autowired PoderesPort poderes;

    private void responde(ResponseDefinitionBuilder respuesta) {
        SERVICIOS.stubFor(post(urlEqualTo("/poderes/evaluar-firma")).willReturn(respuesta));
    }

    private EvaluacionPoderes evaluar() {
        return poderes.evaluarFirma("0011223344", 120_000_000L, new Rut("15975346-8"), List.of());
    }

    @Test
    void enviaElCuerpoDelContratoConElJwtYElCorrelationIdDeLaPeticion() {
        UUID op = operacion(120_000_000);
        jdbc.update("insert into firma (id, operacion_id, usuario_id, rut_firmante, resultado, firmado_en) "
                + "values (gen_random_uuid(), ?, ?, '16482937-5', 'PARCIAL', now())", op, DIEGO);
        jdbc.update("update operacion set estado = 'FIRMA_PARCIAL', version = 1 where id = ?", op);
        poderes("15975346-8", "[\"16482937-5\"]", "FIRMA_COMPLETA", "Directorio");
        String token = token(carla());
        var cabeceras = new HttpHeaders();
        cabeceras.setContentType(MediaType.APPLICATION_JSON);
        cabeceras.setBearerAuth(token);
        cabeceras.set("X-Correlation-Id", "corr-firma-1");

        http.exchange("/operaciones/firmas", HttpMethod.POST,
                new HttpEntity<>("{\"operacionIds\":[\"" + op + "\"]}", cabeceras), String.class);

        SERVICIOS.verify(postRequestedFor(urlEqualTo("/poderes/evaluar-firma"))
                .withHeader("Authorization", equalTo("Bearer " + token))
                .withHeader("X-Correlation-Id", equalTo("corr-firma-1"))
                .withHeader("Content-Type", com.github.tomakehurst.wiremock.client.WireMock.containing("application/json"))
                .withRequestBody(equalToJson("""
                        {"cuenta":"0011223344","monto":120000000,"rutFirmante":"15975346-8",
                         "firmantesPrevios":["16482937-5"]}""")));
    }

    @Test
    void elRutVaSinPuntosYConLaKEnMayuscula() {
        responde(okJson("{\"resultado\":\"SIN_PODERES\",\"grupo\":null}"));

        poderes.evaluarFirma("0011223344", 1L, new Rut("78222333-k"), List.of(new Rut("96555444-0")));

        SERVICIOS.verify(postRequestedFor(urlEqualTo("/poderes/evaluar-firma")).withRequestBody(equalToJson(
                "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"78222333-K\","
                        + "\"firmantesPrevios\":[\"96555444-0\"]}")));
    }

    @Test
    void interpretaLosCuatroResultados() {
        responde(okJson("{\"resultado\":\"FIRMA_PARCIAL\",\"grupo\":\"Directorio\"}"));
        assertThat(evaluar()).isEqualTo(new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_PARCIAL, "Directorio"));
        responde(okJson("{\"resultado\":\"FIRMA_COMPLETA\",\"grupo\":\"Directorio\"}"));
        assertThat(evaluar()).isEqualTo(new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_COMPLETA, "Directorio"));
        responde(okJson("{\"resultado\":\"MONTO_EXCEDIDO\",\"grupo\":null}"));
        assertThat(evaluar().resultado()).isEqualTo(ResultadoEvaluacion.MONTO_EXCEDIDO);
        responde(okJson("{\"resultado\":\"SIN_PODERES\"}"));
        assertThat(evaluar().resultado()).isEqualTo(ResultadoEvaluacion.SIN_PODERES);
    }

    @Test
    void lasRespuestasFueraDeContratoSonServicioNoDisponible() {
        List<ResponseDefinitionBuilder> fueraDeContrato = List.of(
                okJson("{\"resultado\":\"FIRMA_COMPLETA\",\"grupo\":null}"),
                okJson("{\"resultado\":\"FIRMA_PARCIAL\"}"),
                okJson("{\"resultado\":\"FIRMA_COMPLETA\",\"grupo\":\"  \"}"),
                okJson("{\"grupo\":\"Directorio\"}"),
                okJson("{\"resultado\":\"APROBADA\",\"grupo\":\"Directorio\"}"),
                okJson("{\"resultado\":1}"),
                aResponse().withStatus(200).withBody("no es json"),
                aResponse().withStatus(400).withHeader("Content-Type", "application/problem+json")
                        .withBody("{\"status\":400,\"codigo\":\"SOLICITUD_INVALIDA\"}"),
                aResponse().withStatus(500),
                aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                        .withBody("{\"resultado\":\"FIRMA_PARCIAL\",\"grupo\":\"Directorio\"}"));
        for (var respuesta : fueraDeContrato) {
            responde(respuesta);
            assertThatThrownBy(this::evaluar).isInstanceOf(ServicioNoDisponibleException.class);
        }
    }

    @Test
    void unSimuladorLentoEsServicioNoDisponible() {
        // timeout de lectura de los IT: 700 ms (el real es 2 s)
        responde(okJson("{\"resultado\":\"FIRMA_PARCIAL\",\"grupo\":\"Directorio\"}").withFixedDelay(1_500));

        assertThatThrownBy(this::evaluar).isInstanceOf(ServicioNoDisponibleException.class);
    }
}
