package cl.bancoaustral.tav.msoperaciones.infrastructure.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import cl.bancoaustral.tav.msoperaciones.application.CaducarOperacionesUseCase;
import cl.bancoaustral.tav.msoperaciones.application.ResultadoCaducidad;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

/** HU-08, E5 y E8: programación del job (cron, zona, ShedLock) y su manejo de errores, sin Spring. */
@ExtendWith(OutputCaptureExtension.class)
class CaducidadJobTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final CronExpression CRON = CronExpression.parse("0 30 23 * * *");

    static Method metodo() throws NoSuchMethodException {
        return CaducidadJob.class.getMethod("ejecutar");
    }

    @Test
    void e5SeProgramaALas2330EnLaZonaDeChileConCronConfigurable() throws Exception {
        Scheduled programado = metodo().getAnnotation(Scheduled.class);
        assertThat(programado.cron()).isEqualTo("${tav.caducidad.cron:0 30 23 * * *}");
        assertThat(programado.zone()).isEqualTo("America/Santiago");
    }

    @Test
    void e6UsaElBloqueoCaducidadDeShedLock() throws Exception {
        SchedulerLock bloqueo = metodo().getAnnotation(SchedulerLock.class);
        assertThat(bloqueo.name()).isEqualTo("caducidad");
        assertThat(bloqueo.lockAtMostFor()).isEqualTo("PT10M");
        assertThat(bloqueo.lockAtLeastFor()).isEqualTo("PT1M");
    }

    @Test
    void e5EnVeranoSeDisparaALas2330DeChile0230Utc() {
        var desde = ZonedDateTime.of(LocalDateTime.of(2026, 12, 15, 12, 0), CHILE);
        ZonedDateTime proximo = CRON.next(desde);
        assertThat(proximo.toLocalDateTime()).isEqualTo(LocalDateTime.of(2026, 12, 15, 23, 30));
        assertThat(proximo.toInstant().toString()).isEqualTo("2026-12-16T02:30:00Z");
    }

    @Test
    void e5EnInviernoSeDisparaALas2330DeChile0330Utc() {
        var desde = ZonedDateTime.of(LocalDateTime.of(2027, 7, 15, 12, 0), CHILE);
        assertThat(CRON.next(desde).toInstant().toString()).isEqualTo("2027-07-16T03:30:00Z");
    }

    @Test
    void e5AlEntrarAlHorarioDeVeranoDeSeptiembreLas2330ExistenYSeDisparaUnaVez() {
        // 2027-09-05 a las 00:00 los relojes pasan a las 01:00: las 23:30 del 4 existen una sola vez
        var desde = ZonedDateTime.of(LocalDateTime.of(2027, 9, 4, 12, 0), CHILE);
        ZonedDateTime proximo = CRON.next(desde);
        assertThat(proximo.toLocalDateTime()).isEqualTo(LocalDateTime.of(2027, 9, 4, 23, 30));
        assertThat(CRON.next(proximo).toLocalDate()).isEqualTo(java.time.LocalDate.of(2027, 9, 5));
    }

    @Test
    void e5AlVolverAlHorarioDeInviernoDeAbrilLas2330PuedenRepetirseYLaCorridaEsIdempotente() {
        // 2027-04-04 a las 00:00 los relojes vuelven a las 23:00 del 3: las 23:30 del 3 ocurren dos veces.
        // Spring dispara las dos; la segunda corrida no encuentra candidatas (idempotencia, CaducidadIT e5).
        var desde = ZonedDateTime.of(LocalDateTime.of(2027, 4, 3, 12, 0), CHILE);
        ZonedDateTime primero = CRON.next(desde);
        assertThat(primero.toLocalDateTime()).isEqualTo(LocalDateTime.of(2027, 4, 3, 23, 30));
        assertThat(primero.toInstant().toString()).isEqualTo("2027-04-04T02:30:00Z");
        ZonedDateTime segundo = CRON.next(primero);
        assertThat(segundo.toLocalDateTime()).isEqualTo(LocalDateTime.of(2027, 4, 3, 23, 30));
        assertThat(segundo.toInstant().toString()).isEqualTo("2027-04-04T03:30:00Z");
    }

    @Test
    void registraElResumenDeLaCorrida(CapturedOutput salida) {
        var job = new CaducidadJob(new CaducarOperacionesUseCase(null, null) {
            @Override
            public ResultadoCaducidad ejecutar() {
                return new ResultadoCaducidad(3, 1, 2);
            }
        });
        job.ejecutar();
        assertThat(salida.getOut())
                .contains("Caducidad terminada: 3 caducadas, 1 omitidas por concurrencia, 2 fallidas");
    }

    @Test
    void e8SiElCasoDeUsoFallaRegistraElErrorYNoLanza(CapturedOutput salida) {
        var job = new CaducidadJob(new CaducarOperacionesUseCase(null, null) {
            @Override
            public ResultadoCaducidad ejecutar() {
                throw new IllegalStateException("No se pudo leer las candidatas de la caducidad");
            }
        });
        assertThatCode(job::ejecutar).doesNotThrowAnyException();
        assertThat(salida.getOut()).contains("La caducidad no pudo ejecutarse")
                .contains("No se pudo leer las candidatas");
    }
}
