package cl.bancoaustral.tav.msferiados.infrastructure.config;

import cl.bancoaustral.tav.msferiados.application.ConsultarDiaHabilUseCase;
import cl.bancoaustral.tav.msferiados.application.ConsultarFeriadosUseCase;
import cl.bancoaustral.tav.msferiados.application.port.out.FeriadoRepositoryPort;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Los casos de uso son POJOs: se registran aquí como beans (services/CLAUDE.md). */
@Configuration
@EnableCaching
public class CasosDeUsoConfig {

    @Bean
    ConsultarFeriadosUseCase consultarFeriadosUseCase(FeriadoRepositoryPort feriados) {
        return new ConsultarFeriadosUseCase(feriados);
    }

    @Bean
    ConsultarDiaHabilUseCase consultarDiaHabilUseCase(FeriadoRepositoryPort feriados) {
        return new ConsultarDiaHabilUseCase(feriados);
    }
}
