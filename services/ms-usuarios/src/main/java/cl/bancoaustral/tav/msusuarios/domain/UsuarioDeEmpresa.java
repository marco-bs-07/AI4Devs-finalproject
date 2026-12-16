package cl.bancoaustral.tav.msusuarios.domain;

import java.util.Objects;
import java.util.UUID;

/** Usuario vinculado a una empresa, solo con lo que muestra la consulta de operaciones (HU-06): id, RUT y nombre. */
public record UsuarioDeEmpresa(UUID id, String rut, String nombre) {

    public UsuarioDeEmpresa {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rut, "rut");
        Objects.requireNonNull(nombre, "nombre");
    }
}
