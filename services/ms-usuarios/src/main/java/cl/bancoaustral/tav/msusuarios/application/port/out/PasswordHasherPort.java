package cl.bancoaustral.tav.msusuarios.application.port.out;

public interface PasswordHasherPort {
    boolean coincide(String password, String hash);
}
