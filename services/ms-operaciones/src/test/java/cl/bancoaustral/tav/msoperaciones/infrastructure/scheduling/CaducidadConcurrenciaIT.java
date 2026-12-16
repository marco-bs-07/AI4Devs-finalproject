package cl.bancoaustral.tav.msoperaciones.infrastructure.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import cl.bancoaustral.tav.msoperaciones.application.port.out.AnulacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CaducidadRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.LiberacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.domain.Anulacion;
import cl.bancoaustral.tav.msoperaciones.domain.Caducidad;
import cl.bancoaustral.tav.msoperaciones.domain.Liberacion;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.CargoRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.LlamadaRemota;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.PoderesRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.persistence.AnulacionRepositoryAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.persistence.CaducidadRepositoryAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.persistence.LiberacionRepositoryAdapter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
 * Concurrencia de la caducidad (spec HU-08, E7). Los puertos reales se envuelven con puntos de espera que detienen
 * una acción en un punto exacto para lanzar otra contra la misma operación, sin esperas por tiempo. A las 23:30 la
 * única carrera real es con la anulación; con la firma y la liberación solo hay carrera con el cron adelantado (S6),
 * por eso esos casos corren a las 10:15.
 */
@Import(CaducidadConcurrenciaIT.PuntosDeEsperaConfig.class)
class CaducidadConcurrenciaIT extends BaseOperacionesIT {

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

    static volatile Punto antesDeGuardarCaducidad;
    static volatile Punto enCargo;
    static volatile Punto antesDeGuardarLiberacion;
    static volatile Punto antesDeGuardarAnulacion;
    static volatile Punto enPoderes;

    static void pasar(Punto p) {
        if (p != null) {
            p.esperar();
        }
    }

    @TestConfiguration
    static class PuntosDeEsperaConfig {

        @Bean
        @Primary
        CaducidadRepositoryPort caducidadConPunto(CaducidadRepositoryAdapter real) {
            return new CaducidadRepositoryPort() {
                @Override
                public List<UUID> candidatas(LocalDate hoy) {
                    return real.candidatas(hoy);
                }

                @Override
                public Optional<Operacion> buscar(UUID operacionId) {
                    return real.buscar(operacionId);
                }

                @Override
                public void guardar(Caducidad caducidad, int versionLeida) {
                    Punto p = antesDeGuardarCaducidad;
                    antesDeGuardarCaducidad = null;
                    pasar(p);
                    real.guardar(caducidad, versionLeida);
                }
            };
        }

        @Bean
        @Primary
        CargoPort cargoConPunto(@Value("${tav.servicios.core.url}") String url, ObjectMapper json) {
            var fabrica = new SimpleClientHttpRequestFactory();
            fabrica.setConnectTimeout(Duration.ofSeconds(1));
            fabrica.setReadTimeout(Duration.ofSeconds(1));
            var real = new CargoRestAdapter(new LlamadaRemota("sim-core-cuentas",
                    RestClient.builder().baseUrl(url).requestFactory(fabrica).build(), json));
            return new CargoPort() {
                @Override
                public ResultadoCargo cargar(UUID idOperacion, String cuenta, long monto) {
                    Punto p = enCargo;
                    enCargo = null;
                    pasar(p);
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
            var fabrica = new SimpleClientHttpRequestFactory();
            fabrica.setConnectTimeout(Duration.ofSeconds(1));
            fabrica.setReadTimeout(Duration.ofSeconds(2));
            var real = new PoderesRestAdapter(new LlamadaRemota("sim-firmas-poderes",
                    RestClient.builder().baseUrl(url).requestFactory(fabrica).build(), json));
            return (cuenta, monto, rut, previos) -> {
                Punto p = enPoderes;
                enPoderes = null;
                pasar(p);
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
                    antesDeGuardarLiberacion = null;
                    pasar(p);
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
        AnulacionRepositoryPort anulacionConPunto(AnulacionRepositoryAdapter real) {
            return new AnulacionRepositoryPort() {
                @Override
                public Optional<Operacion> buscar(UUID operacionId, UUID empresaId) {
                    return real.buscar(operacionId, empresaId);
                }

                @Override
                public void guardar(Anulacion anulacion, int versionLeida) {
                    Punto p = antesDeGuardarAnulacion;
                    antesDeGuardarAnulacion = null;
                    pasar(p);
                    real.guardar(anulacion, versionLeida);
                }
            };
        }
    }

    @Autowired CaducidadJob job;
    @Autowired ObjectMapper json;

    @BeforeEach
    void sinBloqueoVigente() {
        // Vence el bloqueo de otra corrida (no se borra la fila: ver CaducidadIT.liberarBloqueo)
        jdbc.update("update shedlock set lock_until = timezone('utc', now()) - interval '1 second'");
    }

    @AfterEach
    void sinPuntosDeEspera() {
        antesDeGuardarCaducidad = null;
        enCargo = null;
        antesDeGuardarLiberacion = null;
        antesDeGuardarAnulacion = null;
        enPoderes = null;
    }

    private Map<String, Object> fila(UUID op) {
        return jdbc.queryForMap("select estado, estado_cargo, version from operacion where id = ?", op);
    }

    private int eventos(UUID op, String evento) {
        return jdbc.queryForObject("select count(*) from historial_estado where operacion_id = ? and evento = ?",
                Integer.class, op, evento);
    }

    private ResponseEntity<String> anular(String token, UUID op) {
        return enviar(HttpMethod.POST, "/operaciones/" + op + "/anulacion", null, token);
    }

    @Test
    void e7UnaAnulacionEntreLaLecturaYElGuardadoGanaYLaCaducidadLaOmite() throws Exception {
        reloj.fijar(HOY.atTime(23, 30));
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);
        Punto punto = Punto.nuevo();
        antesDeGuardarCaducidad = punto;
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<?> caducidad = hilo.submit(job::ejecutar);
            punto.alcanzado(); // la caducidad leyó REGISTRADA v0

            var anulacion = anular(token(ana()), op);
            punto.soltar();
            caducidad.get(20, TimeUnit.SECONDS);

            assertThat(anulacion.getStatusCode()).as(anulacion.getBody()).isEqualTo(HttpStatus.OK);
            assertThat(fila(op)).containsEntry("estado", "ANULADA").containsEntry("version", 1);
            assertThat(eventos(op, "CADUCIDAD")).isZero();
            assertThat(eventos(op, "ANULACION")).isEqualTo(1);
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e7P6SiLaCaducidadGanaLaAnulacionReleeYRespondeCaducada() throws Exception {
        reloj.fijar(HOY.atTime(23, 30));
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "FIRMADA", HOY);
        Punto punto = Punto.nuevo();
        antesDeGuardarAnulacion = punto;
        String anaToken = token(ana());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> anulacion = hilo.submit(() -> anular(anaToken, op));
            punto.alcanzado(); // la anulación leyó FIRMADA v0 y va a guardar

            job.ejecutar();
            punto.soltar();

            ResponseEntity<String> r = anulacion.get(20, TimeUnit.SECONDS);
            assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(json.readTree(r.getBody()).get("detail").asText())
                    .isEqualTo("La operación está Caducada y no se puede anular");
            assertThat(fila(op)).containsEntry("estado", "CADUCADA").containsEntry("version", 1);
            assertThat(eventos(op, "ANULACION")).isZero();
            assertThat(eventos(op, "CADUCIDAD")).isEqualTo(1);
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e7UnaFirmaEntreLaLecturaYElGuardadoYLaCaducidadReleeYCaducaConLaFirmaConservada() throws Exception {
        UUID op = operacion(LOS_ROBLES, 120_000_000L, "REGISTRADA", HOY); // cron adelantado: 10:15
        poderes("16482937-5", "[]", "FIRMA_PARCIAL", "Directorio");
        Punto punto = Punto.nuevo();
        antesDeGuardarCaducidad = punto;
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<?> caducidad = hilo.submit(job::ejecutar);
            punto.alcanzado();

            JsonNode firma = json.readTree(firmarLote(token(diego()), op).getBody()).at("/resultados/0");
            assertThat(firma.get("resultado").asText()).isEqualTo("FIRMA_PARCIAL");
            punto.soltar();
            caducidad.get(20, TimeUnit.SECONDS);

            assertThat(fila(op)).containsEntry("estado", "CADUCADA").containsEntry("version", 2);
            assertThat(jdbc.queryForObject("select estado_anterior from historial_estado where operacion_id = ? "
                    + "and evento = 'CADUCIDAD'", String.class, op)).isEqualTo("FIRMA_PARCIAL");
            assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, op))
                    .isEqualTo(1);
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e7UnaLiberacionConElCargoEnCursoHaceQueLaCaducidadLaOmita() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY); // cron adelantado: 10:15
        cargo("0011223344", "OK");
        Punto enCaducidad = Punto.nuevo();
        Punto enCore = Punto.nuevo();
        antesDeGuardarCaducidad = enCaducidad;
        enCargo = enCore;
        String anaToken = token(ana());
        var hilos = Executors.newFixedThreadPool(2);
        try {
            Future<?> caducidad = hilos.submit(job::ejecutar);
            enCaducidad.alcanzado(); // la caducidad leyó FIRMADA / SIN_CARGO v1
            Future<ResponseEntity<String>> liberacion = hilos.submit(() -> liberarLote(anaToken, op));
            enCore.alcanzado(); // la liberación ya guardó FIRMADA / EN_PROCESO y está en el core

            enCaducidad.soltar();
            caducidad.get(20, TimeUnit.SECONDS);
            assertThat(fila(op)).containsEntry("estado", "FIRMADA").containsEntry("estado_cargo", "EN_PROCESO");
            enCore.soltar();

            JsonNode resultado = json.readTree(liberacion.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0");
            assertThat(resultado.get("resultado").asText()).isEqualTo("LIBERADA");
            assertThat(fila(op)).containsEntry("estado", "LIBERADA").containsEntry("estado_cargo", "APLICADO");
            assertThat(eventos(op, "CADUCIDAD")).isZero();
        } finally {
            hilos.shutdownNow();
        }
    }

    @Test
    void e7SiLaCaducidadGanaLaLiberacionRechazaSinLlamarAlCore() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY); // cron adelantado: 10:15
        cargo("0011223344", "OK");
        Punto punto = Punto.nuevo();
        antesDeGuardarLiberacion = punto;
        String anaToken = token(ana());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> liberacion = hilo.submit(() -> liberarLote(anaToken, op));
            punto.alcanzado(); // la liberación leyó FIRMADA y va a pasar a EN_PROCESO

            job.ejecutar();
            punto.soltar();

            JsonNode resultado = json.readTree(liberacion.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0");
            assertThat(resultado.get("resultado").asText()).isEqualTo("RECHAZADA");
            assertThat(resultado.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
            assertThat(fila(op)).containsEntry("estado", "CADUCADA").containsEntry("estado_cargo", "SIN_CARGO");
            assertThat(llamadasACargos()).isZero();
        } finally {
            hilo.shutdownNow();
        }
    }

    @Test
    void e7SiLaCaducidadGanaLaFirmaRespondeEstadoInvalidoSinCrearLaFirma() throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY); // cron adelantado: 10:15
        poderes("15975346-8", "[]", "FIRMA_COMPLETA", "Gerencia General");
        Punto punto = Punto.nuevo();
        enPoderes = punto;
        String carlaToken = token(carla());
        var hilo = Executors.newSingleThreadExecutor();
        try {
            Future<ResponseEntity<String>> firma = hilo.submit(() -> firmarLote(carlaToken, op));
            punto.alcanzado(); // la firma leyó REGISTRADA v0 y evalúa poderes

            job.ejecutar();
            punto.soltar();

            JsonNode resultado = json.readTree(firma.get(20, TimeUnit.SECONDS).getBody()).at("/resultados/0");
            assertThat(resultado.get("resultado").asText()).isEqualTo("RECHAZADA");
            assertThat(resultado.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
            assertThat(fila(op)).containsEntry("estado", "CADUCADA").containsEntry("version", 1);
            assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, op))
                    .isZero();
            assertThat(eventos(op, "FIRMA")).isZero();
        } finally {
            hilo.shutdownNow();
        }
    }
}
