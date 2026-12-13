package cl.bancoaustral.tav.comun.seguridad;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Contexto del usuario propagado por el BFF en el JWT interno (readme §2.5). La empresa es nula
 * mientras el login aún no fija la empresa activa.
 */
public record ContextoUsuario(UUID usuarioId, String rut, UUID empresaId, String tipo, Set<String> funcionalidades) {

    public ContextoUsuario {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(rut, "rut");
        funcionalidades = funcionalidades == null ? Set.of() : Set.copyOf(funcionalidades);
    }

    public boolean tieneFuncionalidad(String funcionalidad) {
        return funcionalidades.contains(funcionalidad);
    }
}
