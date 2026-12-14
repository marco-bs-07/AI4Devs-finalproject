package cl.bancoaustral.tav.simcorecuentas.infrastructure.config;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.SimuladorTimeoutPort;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Escenario forzado de timeout (cuentas con simular_timeout): retiene la petición más que el timeout del cliente
 * (3 s en ms-operaciones, readme §2.1). Configurable con tav.core.retardo-timeout para los IT.
 */
@Component
class SimuladorTimeoutAdapter implements SimuladorTimeoutPort {

    private final Duration retardo;

    SimuladorTimeoutAdapter(@Value("${tav.core.retardo-timeout:5s}") Duration retardo) {
        this.retardo = retardo;
    }

    @Override
    public void esperar() {
        try {
            Thread.sleep(retardo);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
