package cl.bancoaustral.tav.msusuarios.application.port.out;

/** Semillas TOTP aleatorias (20 bytes, RFC 4226 recomienda 160 bits). */
public interface GeneradorSemillaPort {
    byte[] nueva();
}
