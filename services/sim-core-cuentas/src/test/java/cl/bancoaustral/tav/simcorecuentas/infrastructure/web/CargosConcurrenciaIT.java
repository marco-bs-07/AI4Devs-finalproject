package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.simcorecuentas.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;

/** T12 de la spec HU-12a: concurrencia real contra PostgreSQL (SELECT … FOR UPDATE + UNIQUE). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CargosConcurrenciaIT extends BasePostgresIT {

    /** Lanza las tareas a la vez (todas esperan la misma señal) y devuelve sus respuestas. */
    List<ResponseEntity<JsonNode>> enParalelo(List<Callable<ResponseEntity<JsonNode>>> tareas) throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(tareas.size());
        CountDownLatch salida = new CountDownLatch(1);
        try {
            List<Future<ResponseEntity<JsonNode>>> futuros = new ArrayList<>();
            for (var tarea : tareas) {
                futuros.add(hilos.submit(() -> {
                    salida.await();
                    return tarea.call();
                }));
            }
            salida.countDown();
            List<ResponseEntity<JsonNode>> respuestas = new ArrayList<>();
            for (var f : futuros) {
                respuestas.add(f.get(30, TimeUnit.SECONDS));
            }
            return respuestas;
        } finally {
            hilos.shutdownNow();
        }
    }

    Callable<ResponseEntity<JsonNode>> cargar(UUID id, String cuenta, long monto) {
        String token = tokenDeUsuario();
        return () -> post("/cargos", cargo(id, cuenta, monto), token, JsonNode.class);
    }

    @Test
    void dosCargosSimultaneosDeLaMismaOperacionDescuentanUnaVez() throws Exception {
        UUID x = UUID.randomUUID();

        var respuestas = enParalelo(List.of(cargar(x, "0011223344", 1_000), cargar(x, "0011223344", 1_000)));

        assertThat(respuestas).allSatisfy(r -> {
            assertThat(r.getStatusCode().value()).isEqualTo(200);
            assertThat(r.getBody().get("resultado").asText()).isEqualTo("OK");
            assertThat(r.getBody().get("saldoResultante").asLong()).isEqualTo(1_999_999_000L);
        });
        assertThat(movimientos(x)).isEqualTo(1);
        assertThat(saldo("0011223344")).isEqualTo(1_999_999_000L);
    }

    @Test
    void mismaOperacionEnCuentasDistintasDaUnOkYUn409() throws Exception {
        UUID x = UUID.randomUUID();

        var respuestas = enParalelo(List.of(cargar(x, "0011223344", 1_000), cargar(x, "0022334455", 1_000)));

        assertThat(respuestas).extracting(r -> r.getStatusCode().value()).containsExactlyInAnyOrder(200, 409);
        assertThat(movimientos(x)).isEqualTo(1);
        assertThat(saldo("0011223344") + saldo("0022334455")).isEqualTo(2_300_000_000L - 1_000);
    }

    @Test
    void cargosDistintosSobreUnaCuentaDejanElSaldoExacto() throws Exception {
        List<Callable<ResponseEntity<JsonNode>>> tareas = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tareas.add(cargar(UUID.randomUUID(), "0011223344", 1_000_000));
        }

        var respuestas = enParalelo(tareas);

        assertThat(respuestas).allSatisfy(r -> assertThat(r.getBody().get("resultado").asText()).isEqualTo("OK"));
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L - 10_000_000L);
        assertThat(respuestas).extracting(r -> r.getBody().get("saldoResultante").asLong()).doesNotHaveDuplicates();
    }

    @Test
    void dosReversasSimultaneasAbonanUnaVez() throws Exception {
        UUID x = UUID.randomUUID();
        post("/cargos", cargo(x, "0011223344", 5_000), tokenDeUsuario(), JsonNode.class);
        String token = tokenDeUsuario();
        Callable<ResponseEntity<JsonNode>> reversa = () -> post("/cargos/" + x + "/reversa", null, token,
                JsonNode.class);

        var respuestas = enParalelo(List.of(reversa, reversa));

        assertThat(respuestas).allSatisfy(r -> {
            assertThat(r.getStatusCode().value()).isEqualTo(200);
            assertThat(r.getBody().get("resultado").asText()).isEqualTo("REVERSADA");
        });
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(movimientos(x)).isEqualTo(2);
    }

    @Autowired javax.sql.DataSource dataSource;

    /** Espera (sin dormir) hasta que haya n sesiones del core bloqueadas esperando un lock. */
    void esperarSesionesBloqueadas(int n) {
        long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (jdbc.queryForObject("select count(*) from pg_stat_activity where usename = 'core' "
                + "and wait_event_type = 'Lock'", Integer.class) < n) {
            if (System.nanoTime() > limite) {
                throw new AssertionError("No se bloquearon " + n + " sesiones");
            }
            Thread.onSpinWait();
        }
    }

    /**
     * Hallazgo 1 de la revisión: un cargo retenido (la fila de la cuenta está tomada) y una reversa de la misma
     * operación que llega mientras tanto. La reversa espera al cargo y lo reversa: nunca responde NO_APLICA
     * dejando el cargo aplicado.
     */
    @Test
    void unaReversaQueLlegaDuranteElCargoEsperaYLoReversa() throws Exception {
        UUID x = UUID.randomUUID();
        String token = tokenDeUsuario();
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try (Connection retencion = dataSource.getConnection()) {
            retencion.setAutoCommit(false);
            retencion.createStatement().execute("select * from cuenta where numero = '0011223344' for update");

            Future<ResponseEntity<JsonNode>> cargo = hilos.submit(
                    () -> post("/cargos", cargo(x, "0011223344", 7_000), token, JsonNode.class));
            esperarSesionesBloqueadas(1);
            Future<ResponseEntity<JsonNode>> reversa = hilos.submit(
                    () -> post("/cargos/" + x + "/reversa", null, token, JsonNode.class));
            esperarSesionesBloqueadas(2);

            retencion.commit();

            assertThat(cargo.get(30, TimeUnit.SECONDS).getBody().get("resultado").asText()).isEqualTo("OK");
            assertThat(reversa.get(30, TimeUnit.SECONDS).getBody().get("resultado").asText()).isEqualTo("REVERSADA");
        } finally {
            hilos.shutdownNow();
        }
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(movimientos(x)).isEqualTo(2);
    }
}
