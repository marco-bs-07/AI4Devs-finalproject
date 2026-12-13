package cl.bancoaustral.tav.msusuarios.infrastructure.config;

import cl.bancoaustral.tav.msusuarios.application.AutenticarUseCase;
import cl.bancoaustral.tav.msusuarios.application.ListarEmpresasUseCase;
import cl.bancoaustral.tav.msusuarios.application.port.out.PasswordHasherPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Los casos de uso son POJOs: se registran aquí como beans (services/CLAUDE.md). */
@Configuration
public class CasosDeUsoConfig {

    @Bean
    AutenticarUseCase autenticarUseCase(UsuarioRepositoryPort usuarios, PasswordHasherPort hasher) {
        return new AutenticarUseCase(usuarios, hasher);
    }

    @Bean
    ListarEmpresasUseCase listarEmpresasUseCase(UsuarioRepositoryPort usuarios) {
        return new ListarEmpresasUseCase(usuarios);
    }
}
