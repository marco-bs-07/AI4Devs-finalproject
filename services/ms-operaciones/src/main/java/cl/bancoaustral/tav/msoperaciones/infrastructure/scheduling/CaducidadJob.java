package cl.bancoaustral.tav.msoperaciones.infrastructure.scheduling;

import cl.bancoaustral.tav.msoperaciones.application.CaducarOperacionesUseCase;
import cl.bancoaustral.tav.msoperaciones.application.ResultadoCaducidad;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Caducidad automática (HU-08, RN-21): todos los días a las 23:30 de Chile. Con varias instancias, ShedLock deja
 * correr una sola (lockAtLeastFor evita que otra la repita en el mismo minuto). Si la corrida falla, se registra y
 * no se propaga: las pendientes caducan en la siguiente ejecución (P3).
 */
@Component
public class CaducidadJob {

    static final String CRON = "${tav.caducidad.cron:0 30 23 * * *}";
    static final String ZONA = "America/Santiago";

    private static final Logger LOG = LoggerFactory.getLogger(CaducidadJob.class);

    private final CaducarOperacionesUseCase caducar;

    public CaducidadJob(CaducarOperacionesUseCase caducar) {
        this.caducar = caducar;
    }

    @Scheduled(cron = CRON, zone = ZONA)
    @SchedulerLock(name = "caducidad", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")
    public void ejecutar() {
        try {
            ResultadoCaducidad r = caducar.ejecutar();
            LOG.info("Caducidad terminada: {} caducadas, {} omitidas por concurrencia, {} fallidas", r.caducadas(),
                    r.omitidas(), r.fallidas());
        } catch (RuntimeException e) {
            LOG.error("La caducidad no pudo ejecutarse: {}", e.toString());
        }
    }
}
