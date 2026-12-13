package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.config;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Reloj inyectable con la hora de Chile. Nunca usar now() sin Clock. */
@Configuration
public class ClockConfig {

    public static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");

    @Bean
    public Clock clock() {
        return Clock.system(ZONA_CHILE);
    }
}
