package cl.bancoaustral.tav.msoperaciones.infrastructure.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Activa los jobs (HU-08). Los IT la apagan con {@code tav.caducidad.habilitada=false} y llaman al job a mano. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "tav.caducidad.habilitada", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
