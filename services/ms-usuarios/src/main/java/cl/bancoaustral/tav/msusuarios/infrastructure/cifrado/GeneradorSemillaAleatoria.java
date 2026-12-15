package cl.bancoaustral.tav.msusuarios.infrastructure.cifrado;

import cl.bancoaustral.tav.msusuarios.application.port.out.GeneradorSemillaPort;
import java.security.SecureRandom;
import org.springframework.stereotype.Component;

@Component
public class GeneradorSemillaAleatoria implements GeneradorSemillaPort {

    static final int LARGO_SEMILLA = 20;
    private final SecureRandom aleatorio = new SecureRandom();

    @Override
    public byte[] nueva() {
        byte[] semilla = new byte[LARGO_SEMILLA];
        aleatorio.nextBytes(semilla);
        return semilla;
    }
}
