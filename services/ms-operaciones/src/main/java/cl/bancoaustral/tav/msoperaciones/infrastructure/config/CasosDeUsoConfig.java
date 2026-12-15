package cl.bancoaustral.tav.msoperaciones.infrastructure.config;

import cl.bancoaustral.tav.msoperaciones.application.BandejaFirmaUseCase;
import cl.bancoaustral.tav.msoperaciones.application.FirmarLoteUseCase;
import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.application.RegistrarOperacionUseCase;
import cl.bancoaustral.tav.msoperaciones.application.port.out.BancosPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CalendarioPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.OperacionRepositoryPort;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Los casos de uso son POJOs: se registran aquí como beans (services/CLAUDE.md). */
@Configuration
public class CasosDeUsoConfig {

    @Bean
    RegistrarOperacionUseCase registrarOperacionUseCase(CalendarioPort calendario, BancosPort bancos,
            CuentasPort cuentas, OperacionRepositoryPort operaciones, Clock reloj,
            @Value("${tav.registro.presupuesto:3s}") Duration presupuesto) {
        return new RegistrarOperacionUseCase(calendario, bancos, cuentas, operaciones, reloj, presupuesto);
    }

    @Bean
    FirmarLoteUseCase firmarLoteUseCase(FirmaRepositoryPort firmas, PoderesPort poderes, Clock reloj,
            @Value("${tav.firma.presupuesto:2s}") Duration presupuesto) {
        return new FirmarLoteUseCase(firmas, poderes, reloj, presupuesto);
    }

    @Bean
    BandejaFirmaUseCase bandejaFirmaUseCase(FirmaRepositoryPort firmas, Clock reloj) {
        return new BandejaFirmaUseCase(firmas, reloj);
    }
}
