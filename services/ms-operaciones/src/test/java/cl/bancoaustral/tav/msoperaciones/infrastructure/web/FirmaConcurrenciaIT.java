package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.LlamadaRemota;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.PoderesRestAdapter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Dos firmas a la vez sobre la misma operación (spec HU-04: T9, T18, T19). Una barrera hace que las dos evaluaciones
 * lleguen al simulador con las mismas firmas previas (ninguna), así que la carrera se produce siempre: una gana y la
 * otra choca con la versión, relee y se vuelve a evaluar.
 */
@Import(FirmaConcurrenciaIT.BarreraConfig.class)
class FirmaConcurrenciaIT extends BaseOperacionesIT {

    private static final String CARLA_RUT = "15975346-8";
    private static final String DIEGO_RUT = "16482937-5";

    /** La primera evaluación de cada hilo espera a la del otro; las siguientes (el reintento) pasan directo. */
    static final AtomicBoolean BARRERA_ACTIVA = new AtomicBoolean(false);
    static volatile CyclicBarrier barrera = new CyclicBarrier(2);
    static final ThreadLocal<Boolean> YA_ESPERO = ThreadLocal.withInitial(() -> false);

    @TestConfiguration
    static class BarreraConfig {
        @Bean
        @Primary
        PoderesPort poderesConBarrera(@Value("${tav.servicios.poderes.url}") String url, ObjectMapper json) {
            // Misma fábrica que ClientesRestConfig (HttpURLConnection con timeouts)
            var fabrica = new SimpleClientHttpRequestFactory();
            fabrica.setConnectTimeout(java.time.Duration.ofSeconds(1));
            fabrica.setReadTimeout(java.time.Duration.ofSeconds(2));
            var real = new PoderesRestAdapter(new LlamadaRemota("sim-firmas-poderes",
                    RestClient.builder().baseUrl(url).requestFactory(fabrica).build(), json));
            return (cuenta, monto, rut, previos) -> {
                if (BARRERA_ACTIVA.get() && !YA_ESPERO.get()) {
                    YA_ESPERO.set(true);
                    try {
                        barrera.await(5, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        throw new IllegalStateException("La barrera no se completó", e);
                    }
                }
                return real.evaluarFirma(cuenta, monto, rut, previos);
            };
        }
    }

    @Autowired ObjectMapper json;

    private List<JsonNode> enParalelo(UUID op, ContextoUsuario... quienes) throws Exception {
        barrera = new CyclicBarrier(quienes.length);
        BARRERA_ACTIVA.set(true);
        var hilos = Executors.newFixedThreadPool(quienes.length);
        try {
            List<Future<ResponseEntity<String>>> futuros = new ArrayList<>();
            for (ContextoUsuario c : quienes) {
                String token = token(c);
                futuros.add(hilos.submit(() -> {
                    YA_ESPERO.set(false);
                    return firmarLote(token, op);
                }));
            }
            List<JsonNode> resultados = new ArrayList<>();
            for (var f : futuros) {
                ResponseEntity<String> r = f.get(15, TimeUnit.SECONDS);
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
                resultados.add(json.readTree(r.getBody()).at("/resultados/0"));
            }
            return resultados;
        } finally {
            BARRERA_ACTIVA.set(false);
            hilos.shutdownNow();
        }
    }

    private Map<String, Object> fila(UUID op) {
        return jdbc.queryForMap("select estado, version, grupo_firma_completa from operacion where id = ?", op);
    }

    private int eventos(UUID op, String evento) {
        return jdbc.queryForObject("select count(*) from historial_estado where operacion_id = ? and evento = ?",
                Integer.class, op, evento);
    }

    @Test
    void carlaYDiegoALaVezTerminanEnFirmadaConDosFirmas() throws Exception {
        UUID op = operacion(120_000_000);
        poderes(CARLA_RUT, "[]", "FIRMA_PARCIAL", "Directorio");
        poderes(DIEGO_RUT, "[]", "FIRMA_PARCIAL", "Directorio");
        poderes(CARLA_RUT, "[\"" + DIEGO_RUT + "\"]", "FIRMA_COMPLETA", "Directorio");
        poderes(DIEGO_RUT, "[\"" + CARLA_RUT + "\"]", "FIRMA_COMPLETA", "Directorio");

        List<JsonNode> r = enParalelo(op, carla(), diego());

        assertThat(r).as(r.toString()).extracting(n -> n.get("resultado").asText())
                .containsExactlyInAnyOrder("FIRMA_PARCIAL", "FIRMA_COMPLETA");
        assertThat(fila(op)).containsEntry("estado", "FIRMADA").containsEntry("version", 2)
                .containsEntry("grupo_firma_completa", "Directorio");
        assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, op))
                .isEqualTo(2);
        assertThat(eventos(op, "FIRMA")).isEqualTo(2);
        assertThat(eventos(op, "FIRMA_RECHAZADA")).isZero();
        // Las dos primeras evaluaciones sin previos y el reintento del perdedor con la firma del ganador
        assertThat(llamadasAPoderes()).isEqualTo(3);
        var reintento = SERVICIOS.findAll(com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor(
                com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo("/poderes/evaluar-firma"))).stream()
                .map(p -> p.getBodyAsString()).filter(b -> b.contains("\"firmantesPrevios\":[\"")).toList();
        assertThat(reintento).hasSize(1);
    }

    @Test
    void elMismoUsuarioDosVecesALaVezDejaUnaFirmaYUnaFirmaDuplicada() throws Exception {
        UUID op = operacion(120_000_000);
        poderes(CARLA_RUT, "[]", "FIRMA_PARCIAL", "Directorio");

        List<JsonNode> r = enParalelo(op, carla(), carla());

        assertThat(r).extracting(n -> n.get("resultado").asText())
                .containsExactlyInAnyOrder("FIRMA_PARCIAL", "RECHAZADA");
        assertThat(r).extracting(n -> n.get("codigoError").isNull() ? null : n.get("codigoError").asText())
                .containsExactlyInAnyOrder(null, "FIRMA_DUPLICADA");
        assertThat(fila(op)).containsEntry("estado", "FIRMA_PARCIAL").containsEntry("version", 1);
        assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, op))
                .isEqualTo(1);
        assertThat(eventos(op, "FIRMA")).isEqualTo(1);
        assertThat(eventos(op, "FIRMA_RECHAZADA")).isEqualTo(1);
    }
}
