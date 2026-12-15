package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.config;

import cl.bancoaustral.tav.simfirmaspoderes.application.EvaluarFirmaUseCase;
import cl.bancoaustral.tav.simfirmaspoderes.application.ListarGruposUseCase;
import cl.bancoaustral.tav.simfirmaspoderes.application.port.out.GrupoPoderRepositoryPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Los casos de uso son POJOs: se registran aquí como beans (services/CLAUDE.md). */
@Configuration
public class CasosDeUsoConfig {

    @Bean
    EvaluarFirmaUseCase evaluarFirmaUseCase(GrupoPoderRepositoryPort grupos) {
        return new EvaluarFirmaUseCase(grupos);
    }

    @Bean
    ListarGruposUseCase listarGruposUseCase(GrupoPoderRepositoryPort grupos) {
        return new ListarGruposUseCase(grupos);
    }
}
