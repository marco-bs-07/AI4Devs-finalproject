package cl.bancoaustral.tav.msusuarios.domain;

import java.util.Objects;
import java.util.UUID;

/** Usuario del portal, con los datos que necesita la autenticación. */
public record Usuario(UUID id, Rut rut, String nombre, String passwordHash, boolean activo) {
    public Usuario {
        Objects.requireNonNull(id);
        Objects.requireNonNull(rut);
        Objects.requireNonNull(nombre);
        Objects.requireNonNull(passwordHash);
    }
}
