package cl.bancoaustral.tav.simcorecuentas.infrastructure.config;

import cl.bancoaustral.tav.simcorecuentas.application.CargarUseCase;
import cl.bancoaustral.tav.simcorecuentas.application.ConsultarCargoUseCase;
import cl.bancoaustral.tav.simcorecuentas.application.ListarCuentasUseCase;
import cl.bancoaustral.tav.simcorecuentas.application.ReversarCargoUseCase;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.CuentaRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.SimuladorTimeoutPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.TransaccionPort;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Los casos de uso son POJOs: se registran aquí como beans (services/CLAUDE.md). */
@Configuration
public class CasosDeUsoConfig {

    @Bean
    ListarCuentasUseCase listarCuentasUseCase(CuentaRepositoryPort cuentas) {
        return new ListarCuentasUseCase(cuentas);
    }

    @Bean
    CargarUseCase cargarUseCase(CuentaRepositoryPort cuentas, MovimientoRepositoryPort movimientos,
            TransaccionPort transaccion, SimuladorTimeoutPort timeout, Clock reloj) {
        return new CargarUseCase(cuentas, movimientos, transaccion, timeout, reloj);
    }

    @Bean
    ReversarCargoUseCase reversarCargoUseCase(CuentaRepositoryPort cuentas, MovimientoRepositoryPort movimientos,
            TransaccionPort transaccion, Clock reloj) {
        return new ReversarCargoUseCase(cuentas, movimientos, transaccion, reloj);
    }

    @Bean
    ConsultarCargoUseCase consultarCargoUseCase(MovimientoRepositoryPort movimientos) {
        return new ConsultarCargoUseCase(movimientos);
    }
}
