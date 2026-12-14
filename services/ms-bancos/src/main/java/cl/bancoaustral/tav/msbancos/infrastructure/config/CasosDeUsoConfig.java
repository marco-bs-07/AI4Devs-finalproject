package cl.bancoaustral.tav.msbancos.infrastructure.config;

import cl.bancoaustral.tav.msbancos.application.ConsultarBancoUseCase;
import cl.bancoaustral.tav.msbancos.application.ListarBancosUseCase;
import cl.bancoaustral.tav.msbancos.application.port.out.BancoRepositoryPort;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Los casos de uso son POJOs: se registran aquí como beans (services/CLAUDE.md). */
@Configuration
@EnableCaching
public class CasosDeUsoConfig {

    @Bean
    ListarBancosUseCase listarBancosUseCase(BancoRepositoryPort bancos) {
        return new ListarBancosUseCase(bancos);
    }

    @Bean
    ConsultarBancoUseCase consultarBancoUseCase(BancoRepositoryPort bancos) {
        return new ConsultarBancoUseCase(bancos);
    }
}
