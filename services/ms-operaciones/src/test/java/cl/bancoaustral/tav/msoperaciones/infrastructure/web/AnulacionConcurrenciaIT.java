package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import cl.bancoaustral.tav.msoperaciones.application.port.out.AnulacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.LiberacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.domain.Anulacion;
import cl.bancoaustral.tav.msoperaciones.domain.Liberacion;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.CargoRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.LlamadaRemota;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.PoderesRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.persistence.AnulacionRepositoryAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.persistence.LiberacionRepositoryAdapter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Concurrencia de la anulación (spec HU-07, E9). Los puertos reales se envuelven con puntos de espera que detienen
 * una acción en un punto exacto (en el core, en la evaluación de poderes o justo antes de guardar) para lanzar otra
 * contra la misma operación, sin esperas por tiempo.
 */
@Import(AnulacionConcurrenciaIT.PuntosDeEsperaConfig.class)
class AnulacionConcurrenciaIT extends BaseOperacionesIT {

    /** Un punto de espera: avisa que llegó y espera a que el test lo suelte. */
    record Punto(CountDownLatch llegada, CountDownLatch salida) {
        static Punto nuevo() {
            return new Punto(new CountDownLatch(1), new CountDownLatch(1));
        }

        void esperar() {
            llegada.countDown();
            try {
                if (!salida.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("El test no soltó el punto de espera");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }

        void alcanzado() throws InterruptedException {
            assertThat(llegada.await(10, TimeUnit.SECONDS)).as("se alcanzó el punto de espera").isTrue();
        }

        void soltar() {
            salida.countDown();
        }
    }

    static volatile Punto enCargo;
    static volatile Punto enPoderes;
    static volatile Punto antesDeGuardarLiberacion;
    static volatile CyclicBarrier antesDeGuardarAnulacion;
    static volatile Punto antesDeGuardarAnulacionPunto;

    @TestConfiguration
    static class PuntosDeEsperaConfig {

        private static RestClient cliente(String url, Duration lectura) {
            var fabrica = new SimpleClientHttpRequestFactory();
            fabrica.setConnectTimeout(Duration.ofSeconds(1));
            fabrica.setReadTimeout(lectura);
            return RestClient.builder().baseUrl(url).requestFactory(fabrica).build();
        }

        @Bean
        @Primary
        CargoPort cargoConPunto(@Value("${tav.servicios.core.url}") String url, ObjectMapper json) {
            var real = new CargoRestAdapter(new LlamadaRemota("sim-core-cuentas", cliente(url,
                    Duration.ofSeconds(1)), json));
            return new CargoPort() {
                @Override
                public ResultadoCargo cargar(UUID idOperacion, String cuenta, long monto) {
                    Punto p = enCargo;
                    if (p != null) {
                        enCargo = null;
                        p.esperar();
                    }
                    return real.cargar(idOperacion, cuenta, monto);
                }

                @Override
                public ResultadoReversa reversar(UUID idOperacion) {
                    return real.reversar(idOperacion);
                }
            };
        }

        @Bean
        @Primary
        PoderesPort poderesConPunto(@Value("${tav.servicios.poderes.url}") String url, ObjectMapper json) {
            var real = new PoderesRestAdapter(new LlamadaRemota("sim-firmas-poderes", cliente(url,
                    Duration.ofSeconds(2)), json));
            return (cuenta, monto, rut, previos) -> {
                Punto p = enPoderes;
                if (p != null) {
                    enPoderes = null;
                    p.esperar();
                }
                return real.evaluarFirma(cuenta, monto, rut, previos);
            };
        }

        @Bean
        @Primary
        LiberacionRepositoryPort liberacionConPunto(LiberacionRepositoryAdapter real) {
            return new LiberacionRepositoryPort() {
                @Override
                public Optional<Operacion> buscar(UUID operacionId, UUID empresaId) {
                    return real.buscar(operacionId, empresaId);
                }

                @Override
                public void guardar(Liberacion liberacion, int versionLeida) {
                    Punto p = antesDeGuardarLiberacion;
                    if (p != null) {
                        antesDeGuardarLiberacion = null;
                        p.esperar();
                    }
                    real.guardar(liberacion, versionLeida);
                }

                @Override
                public List<Operacion> bandeja(UUID empresaId, LocalDate desde) {
                    return real.bandeja(empresaId, desde);
                }
            };
        }

        @Bean
        @Primary
        AnulacionRepositoryPort anulacionConBarrera(AnulacionRepositoryAdapter real) {
            return new AnulacionRepositoryPort() {
                final ThreadLocal<Boolean> yaEspero = ThreadLocal.withInitial(() -> false);

                @Override
                public Optional<Operacion> buscar(UUID operacionId, UUID empresaId) {
                    return real.buscar(operacionId, empresaId);
                }

                @Override
                public void guardar(Anulacion anulacion, int versionLeida) {
                    Punto p = antesDeGuardarAnulacionPunto;
                    if (p != null) {
                        antesDeGuardarAnulacionPunto = null;
                        p.esperar();
                    }
                    CyclicBarrier b = antesDeGuardarAnulacion;
                    if (b != null && !yaEspero.get()) {
                        yaEspero.set(true);
                        try {
                            b.await(10, TimeUnit.SECONDS);
                        } catch (Exception e) {
                            throw new IllegalStateException("La barrera no se completó", e);
                        }
                    }
                    real.guardar(anulacion, versionLeida);
                }
            };
        }
    }

    @Autowired ObjectMapper json;

    @AfterEach
    void sinPuntosDeEspera() {
        enCargo = null;
        enPoderes = null;
        antesDeGuardarLiberacion = null;
        antesDeGuardarAnulacion = null;
        antesDeGuardarAnulacionPunto = null;
    }

    private ResponseEntity<String> anular(String token, UUID op) {
        return enviar(HttpMethod.POST, "/operaciones/" + op + "/anulacion", null, token);
    }

    private Map<String, Object> fila(UUID op) {
        return jdbc.queryForMap("select estado, estado_cargo, version from operacion where id = ?", op);
    }

    private int eventos(UUID op, String evento) {
        return jdbc.queryForObject("select count(*) from historial_estado where operacion_id = ? and evento = ?",
                Integer.class, op, evento);
    }

    @Test
    void e9AnularMientrasElCargoEstaEnElCoreEs409YLaLiberacionTermina() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        cargo("0011223344", "OK");
        Punto punto = Punto.nuevo();
        enCargo = punto;
        String anaToken = token(ana());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> liberacion = hilo.submit(() -> liberarLote(anaToken, op));
            punto.alcanzado();

            var anulacion = anular(anaToken, op);
            punto.soltar();

            assertThat(anulacion.getStatusCode()).as(anulacion.getBody()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(json.readTree(anulacion.getBody()).get("detail").asText())
                    .isEqualTo("La operación tiene un cargo en curso");
            assertThat(json.readTree(liberacion.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0/resultado")
                    .asText()).isEqualTo("LIBERADA");
            assertThat(fila(op)).containsEntry("estado", "LIBERADA").containsEntry("estado_cargo", "APLICADO");
            assertThat(eventos(op, "ANULACION")).isZero();
            assertThat(llamadasACargos()).isEqualTo(1);
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e9SiLaAnulacionGanaLaLiberacionVeAnuladaYNoLlamaAlCore() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        cargo("0011223344", "OK");
        Punto punto = Punto.nuevo();
        antesDeGuardarLiberacion = punto;
        String anaToken = token(ana());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> liberacion = hilo.submit(() -> liberarLote(anaToken, op));
            punto.alcanzado(); // la liberación leyó FIRMADA y va a pasar a EN_PROCESO

            var anulacion = anular(anaToken, op);
            punto.soltar();

            assertThat(anulacion.getStatusCode()).as(anulacion.getBody()).isEqualTo(HttpStatus.OK);
            JsonNode resultado = json.readTree(liberacion.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0");
            assertThat(resultado.get("resultado").asText()).isEqualTo("RECHAZADA");
            assertThat(resultado.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
            assertThat(fila(op)).containsEntry("estado", "ANULADA").containsEntry("estado_cargo", "SIN_CARGO");
            assertThat(llamadasACargos()).isZero();
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e9AnularDuranteLaEvaluacionDePoderesGanaYLaFirmaEsEstadoInvalido() throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);
        poderes("15975346-8", "[]", "FIRMA_COMPLETA", "Gerencia General");
        Punto punto = Punto.nuevo();
        enPoderes = punto;
        String carlaToken = token(carla());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> firma = hilo.submit(() -> firmarLote(carlaToken, op));
            punto.alcanzado();

            var anulacion = anular(token(ana()), op);
            // 1 ms basta para ordenar el historial; más agotaría el presupuesto de 2 s de la firma (reloj de negocio)
            reloj.fijar(AHORA.plusNanos(1_000_000));
            punto.soltar();

            assertThat(anulacion.getStatusCode()).as(anulacion.getBody()).isEqualTo(HttpStatus.OK);
            JsonNode resultado = json.readTree(firma.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0");
            assertThat(resultado.get("resultado").asText()).isEqualTo("RECHAZADA");
            assertThat(resultado.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
            assertThat(fila(op)).containsEntry("estado", "ANULADA");
            assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, op))
                    .isZero();
            assertThat(eventos(op, "FIRMA")).isZero();
            // La firma tardía deja su rechazo en el historial (HU-04), con la operación ya ANULADA y después de ella
            List<Map<String, Object>> historial = jdbc.queryForList("select evento, estado_anterior, estado_nuevo, "
                    + "detalle from historial_estado where operacion_id = ? order by ocurrido_en", op);
            assertThat(historial).hasSize(2);
            assertThat(historial.get(0)).containsEntry("evento", "ANULACION");
            assertThat(historial.get(1)).containsEntry("evento", "FIRMA_RECHAZADA")
                    .containsEntry("estado_anterior", "ANULADA").containsEntry("estado_nuevo", "ANULADA")
                    .containsEntry("detalle", "ESTADO_INVALIDO");
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e9UnaFirmaGanaLaCarreraYLaAnulacionRelePasaYAnulaConLaFirmaConservada() throws Exception {
        UUID op = operacion(LOS_ROBLES, 120_000_000L, "REGISTRADA", HOY);
        poderes("16482937-5", "[]", "FIRMA_PARCIAL", "Directorio");
        Punto punto = Punto.nuevo();
        antesDeGuardarAnulacionPunto = punto;
        String anaToken = token(ana());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> anulacion = hilo.submit(() -> anular(anaToken, op));
            punto.alcanzado(); // la anulación leyó REGISTRADA v0 y va a guardar

            JsonNode firma = json.readTree(firmarLote(token(diego()), op).getBody()).at("/resultados/0");
            assertThat(firma.get("resultado").asText()).isEqualTo("FIRMA_PARCIAL");
            reloj.fijar(AHORA.plusMinutes(1));
            punto.soltar();

            ResponseEntity<String> r = anulacion.get(20, TimeUnit.SECONDS);
            assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
            assertThat(fila(op)).containsEntry("estado", "ANULADA").containsEntry("version", 2);
            assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, op))
                    .isEqualTo(1);
            assertThat(jdbc.queryForObject("select estado_anterior from historial_estado where operacion_id = ? "
                    + "and evento = 'ANULACION'", String.class, op)).isEqualTo("FIRMA_PARCIAL");
            assertThat(eventos(op, "ANULACION")).isEqualTo(1);
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e9DosAnulacionesALaVezUnaGanaYLaOtraEs409ConUnSoloEvento() throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);
        antesDeGuardarAnulacion = new CyclicBarrier(2);
        String anaToken = token(ana());
        var hilos = Executors.newFixedThreadPool(2);
        try {
            Future<ResponseEntity<String>> uno = hilos.submit(() -> anular(anaToken, op));
            Future<ResponseEntity<String>> dos = hilos.submit(() -> anular(anaToken, op));

            List<Integer> estados = new ArrayList<>();
            List<String> cuerpos = new ArrayList<>();
            for (var f : List.of(uno, dos)) {
                ResponseEntity<String> r = f.get(20, TimeUnit.SECONDS);
                estados.add(r.getStatusCode().value());
                cuerpos.add(r.getBody());
            }

            assertThat(estados).as(cuerpos.toString()).containsExactlyInAnyOrder(200, 409);
            assertThat(cuerpos).anySatisfy(c -> assertThat(c).contains("La operación está Anulada y no se puede anular"));
            assertThat(fila(op)).containsEntry("estado", "ANULADA").containsEntry("version", 1);
            assertThat(eventos(op, "ANULACION")).isEqualTo(1);
        } finally {
            hilos.shutdownNow();
        }
    }
}
