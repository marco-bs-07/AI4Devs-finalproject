package cl.bancoaustral.tav.msoperaciones.infrastructure.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Activa todos los jobs del servicio (hoy solo la caducidad, HU-08). Los IT los apagan con
 * {@code tav.jobs.habilitados=false} y llaman al job a mano.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "tav.jobs.habilitados", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
