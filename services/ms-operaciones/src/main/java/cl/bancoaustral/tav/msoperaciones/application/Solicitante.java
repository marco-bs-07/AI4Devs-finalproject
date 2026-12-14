package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Quién registra: usuario y empresa activa, tomados siempre del JWT interno. */
public record Solicitante(UUID usuarioId, UUID empresaId, Rut empresaRut, Set<String> funcionalidades) {

    public Solicitante {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(empresaId, "empresaId");
        Objects.requireNonNull(empresaRut, "empresaRut");
        funcionalidades = funcionalidades == null ? Set.of() : Set.copyOf(funcionalidades);
    }

    public boolean puede(String funcionalidad) {
        return funcionalidades.contains(funcionalidad);
    }
}
