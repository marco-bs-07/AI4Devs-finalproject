package cl.bancoaustral.tav.msusuarios.application.port.out;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Semillas TOTP cifradas y antirreplay (usuarios.usuario.totp_*). */
public interface SemillaTotpRepositoryPort {

    /** Estado TOTP de un usuario activo; vacío si no existe o está inactivo. */
    Optional<EstadoTotp> estado(UUID usuarioId);

    /** Guarda una semilla nueva y reinicia el último paso usado. */
    void guardarSemilla(UUID usuarioId, byte[] semillaCifrada);

    /**
     * Registra el paso como usado solo si es mayor que el último (UPDATE condicional, atómico).
     *
     * @return false si otro uso del mismo paso (o uno posterior) ganó: el código ya no vale
     */
    boolean registrarPaso(UUID usuarioId, long paso);

    /** Usuarios activos que son APODERADO en al menos una empresa, con su semilla cifrada (puede ser null). */
    List<EstadoTotp.DeUsuario> candidatosATokenVirtual();

    record EstadoTotp(byte[] semillaCifrada, Long ultimoPaso) {
        public record DeUsuario(UUID usuarioId, byte[] semillaCifrada) {}
    }
}
