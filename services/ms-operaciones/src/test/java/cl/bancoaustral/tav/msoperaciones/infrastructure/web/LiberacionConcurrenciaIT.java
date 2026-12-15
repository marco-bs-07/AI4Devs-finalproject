package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.CargoRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.LlamadaRemota;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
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
 * Concurrencia de la liberación (spec HU-05: T11, K1, K2). El cargo real se envuelve con un punto de espera que
 * permite detener una liberación justo en el cargo (operación en EN_PROCESO) y lanzar otra acción contra la misma
 * operación, sin esperas por tiempo.
 */
@Import(LiberacionConcurrenciaIT.PuntoDeEsperaConfig.class)
class LiberacionConcurrenciaIT extends BaseOperacionesIT {

    static volatile CountDownLatch enCargo;
    static volatile CountDownLatch continuar;

    @TestConfiguration
    static class PuntoDeEsperaConfig {
        @Bean
        @Primary
        CargoPort cargoConPuntoDeEspera(@Value("${tav.servicios.core.url}") String url, ObjectMapper json) {
            var fabrica = new SimpleClientHttpRequestFactory();
            fabrica.setConnectTimeout(Duration.ofSeconds(1));
            fabrica.setReadTimeout(Duration.ofSeconds(1));
            var real = new CargoRestAdapter(new LlamadaRemota("sim-core-cuentas",
                    RestClient.builder().baseUrl(url).requestFactory(fabrica).build(), json));
            return new CargoPort() {
                @Override
                public ResultadoCargo cargar(UUID idOperacion, String cuenta, long monto) {
                    CountDownLatch llegada = enCargo;
                    CountDownLatch salida = continuar;
                    if (llegada != null && salida != null) {
                        llegada.countDown();
                        try {
                            if (!salida.await(10, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("El test no liberó el punto de espera");
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(e);
                        }
                    }
                    return real.cargar(idOperacion, cuenta, monto);
                }

                @Override
                public ResultadoReversa reversar(UUID idOperacion) {
                    return real.reversar(idOperacion);
                }
            };
        }
    }

    @Autowired ObjectMapper json;

    @AfterEach
    void sinPuntoDeEspera() {
        enCargo = null;
        continuar = null;
    }

    private Map<String, Object> fila(UUID op) {
        return jdbc.queryForMap("select estado, estado_cargo, version from operacion where id = ?", op);
    }

    private int eventos(UUID op, String evento) {
        return jdbc.queryForObject("select count(*) from historial_estado where operacion_id = ? and evento = ?",
                Integer.class, op, evento);
    }

    @Test
    void k1DosLotesCruzadosALaVezLiberanCadaOperacionUnaSolaVez() throws Exception {
        UUID a = firmada("0011223344", 30_000_000L, HOY);
        UUID b = firmada("0011223344", 20_000_000L, HOY);
        cargo("0011223344", "OK");
        String anaToken = token(ana());
        String carlaToken = token(carla());
        var largada = new CountDownLatch(1);
        var hilos = Executors.newFixedThreadPool(2);
        try {
            Future<ResponseEntity<String>> uno = hilos.submit(() -> {
                largada.await();
                return liberarLote(anaToken, a, b);
            });
            Future<ResponseEntity<String>> dos = hilos.submit(() -> {
                largada.await();
                return liberarLote(carlaToken, b, a);
            });
            largada.countDown();

            List<JsonNode> resultados = new ArrayList<>();
            for (var f : List.of(uno, dos)) {
                ResponseEntity<String> r = f.get(20, TimeUnit.SECONDS);
                assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
                json.readTree(r.getBody()).get("resultados").forEach(resultados::add);
            }

            for (UUID op : List.of(a, b)) {
                List<String> deLaOperacion = resultados.stream()
                        .filter(n -> n.get("operacionId").asText().equals(op.toString()))
                        .map(n -> n.get("resultado").asText() + "/"
                                + (n.get("codigoError").isNull() ? "" : n.get("codigoError").asText()))
                        .toList();
                assertThat(deLaOperacion).as(resultados.toString())
                        .containsExactlyInAnyOrder("LIBERADA/", "RECHAZADA/ESTADO_INVALIDO");
                assertThat(fila(op)).containsEntry("estado", "LIBERADA").containsEntry("estado_cargo", "APLICADO")
                        .containsEntry("version", 3);
                assertThat(eventos(op, "LIBERACION")).isEqualTo(1);
            }
            assertThat(llamadasACargos()).isEqualTo(2);
        } finally {
            hilos.shutdownNow();
        }
    }

    @Test
    void k1BisUnaSegundaLiberacionMientrasLaPrimeraEstaEnElCoreEsEstadoInvalidoSinOtroCargo() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        cargo("0011223344", "OK");
        enCargo = new CountDownLatch(1);
        continuar = new CountDownLatch(1);
        String anaToken = token(ana());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> primera = hilo.submit(() -> liberarLote(anaToken, op));
            assertThat(enCargo.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(fila(op)).containsEntry("estado", "FIRMADA").containsEntry("estado_cargo", "EN_PROCESO");

            JsonNode segunda = json.readTree(liberarLote(token(carla()), op).getBody()).at("/resultados/0");
            continuar.countDown();

            assertThat(segunda.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
            assertThat(json.readTree(primera.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0/resultado")
                    .asText()).isEqualTo("LIBERADA");
            assertThat(llamadasACargos()).isEqualTo(1);
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void k2UnaFirmaTardiaMientrasSeLiberaSeRechazaYNoAlteraLaLiberacion() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        cargo("0011223344", "OK");
        poderes("15975346-8", "[]", "FIRMA_COMPLETA", "Gerencia General");
        enCargo = new CountDownLatch(1);
        continuar = new CountDownLatch(1);
        String anaToken = token(ana());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> liberacion = hilo.submit(() -> liberarLote(anaToken, op));
            assertThat(enCargo.await(10, TimeUnit.SECONDS)).isTrue();

            JsonNode firma = json.readTree(firmarLote(token(carla()), op).getBody()).at("/resultados/0");
            continuar.countDown();

            assertThat(firma.get("resultado").asText()).isEqualTo("RECHAZADA");
            assertThat(json.readTree(liberacion.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0/resultado")
                    .asText()).isEqualTo("LIBERADA");
            assertThat(fila(op)).containsEntry("estado", "LIBERADA").containsEntry("estado_cargo", "APLICADO")
                    .containsEntry("version", 3);
            assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, op))
                    .isZero();
            assertThat(llamadasAPoderes()).isZero();
        } finally {
            hilo.shutdownNow();
        }
    }
}
