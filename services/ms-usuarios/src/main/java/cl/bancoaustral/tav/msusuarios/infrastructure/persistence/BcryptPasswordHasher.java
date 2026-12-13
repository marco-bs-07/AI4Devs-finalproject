package cl.bancoaustral.tav.msusuarios.infrastructure.persistence;

import cl.bancoaustral.tav.msusuarios.application.port.out.PasswordHasherPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/** bcrypt coste 12 (readme §2.5). */
@Component
public class BcryptPasswordHasher implements PasswordHasherPort {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(12);

    @Override
    public boolean coincide(String password, String hash) {
        return encoder.matches(password, hash);
    }
}
