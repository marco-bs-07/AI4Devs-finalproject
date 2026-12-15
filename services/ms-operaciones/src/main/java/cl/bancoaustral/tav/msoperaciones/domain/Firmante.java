package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;
import java.util.UUID;

/** Quién firma: el usuario y su RUT, tomados del JWT interno. */
public record Firmante(UUID usuarioId, Rut rut) {

    public Firmante {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(rut, "rut");
    }
}
