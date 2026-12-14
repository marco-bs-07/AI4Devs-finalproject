package cl.bancoaustral.tav.simcorecuentas.application.port.out;

/** Escenario forzado de timeout: espera más que el timeout del cliente (readme §2.1). */
public interface SimuladorTimeoutPort {
    void esperar();
}
