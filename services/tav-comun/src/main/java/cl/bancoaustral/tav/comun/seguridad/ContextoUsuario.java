package cl.bancoaustral.tav.comun.seguridad;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Contexto del usuario propagado por el BFF en el JWT interno (readme §2.5). La empresa activa
 * ({@code empresaId} y su RUT {@code empresaRut}) es nula mientras el login aún no la fija.
 */
public record ContextoUsuario(UUID usuarioId, String rut, UUID empresaId, String empresaRut, String tipo,
        Set<String> funcionalidades) {

    public ContextoUsuario {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(rut, "rut");
        funcionalidades = funcionalidades == null ? Set.of() : Set.copyOf(funcionalidades);
    }

    /** Hay empresa activa completa (id y RUT): requisito de las operaciones sobre datos de la empresa. */
    public boolean tieneEmpresaActiva() {
        return empresaId != null && empresaRut != null && !empresaRut.isBlank();
    }

    public boolean tieneFuncionalidad(String funcionalidad) {
        return funcionalidades.contains(funcionalidad);
    }
}
