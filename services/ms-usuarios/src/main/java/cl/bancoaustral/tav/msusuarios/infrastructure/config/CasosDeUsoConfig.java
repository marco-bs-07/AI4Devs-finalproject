package cl.bancoaustral.tav.msusuarios.infrastructure.config;

import cl.bancoaustral.tav.msusuarios.application.AutenticarUseCase;
import cl.bancoaustral.tav.msusuarios.application.AprovisionarSemillasUseCase;
import cl.bancoaustral.tav.msusuarios.application.CodigoActualUseCase;
import cl.bancoaustral.tav.msusuarios.application.ListarEmpresasUseCase;
import cl.bancoaustral.tav.msusuarios.application.UsuariosDeEmpresaUseCase;
import cl.bancoaustral.tav.msusuarios.application.ValidarTotpUseCase;
import cl.bancoaustral.tav.msusuarios.application.port.out.CifradoPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.GeneradorSemillaPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.PasswordHasherPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.SemillaTotpRepositoryPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import java.time.Clock;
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

    @Bean
    UsuariosDeEmpresaUseCase usuariosDeEmpresaUseCase(UsuarioRepositoryPort usuarios) {
        return new UsuariosDeEmpresaUseCase(usuarios);
    }

    @Bean
    CodigoActualUseCase codigoActualUseCase(SemillaTotpRepositoryPort semillas, CifradoPort cifrado, Clock reloj) {
        return new CodigoActualUseCase(semillas, cifrado, reloj);
    }

    @Bean
    ValidarTotpUseCase validarTotpUseCase(SemillaTotpRepositoryPort semillas, CifradoPort cifrado, Clock reloj) {
        return new ValidarTotpUseCase(semillas, cifrado, reloj);
    }

    @Bean
    AprovisionarSemillasUseCase aprovisionarSemillasUseCase(SemillaTotpRepositoryPort semillas, CifradoPort cifrado,
            GeneradorSemillaPort generador) {
        return new AprovisionarSemillasUseCase(semillas, cifrado, generador);
    }
}
