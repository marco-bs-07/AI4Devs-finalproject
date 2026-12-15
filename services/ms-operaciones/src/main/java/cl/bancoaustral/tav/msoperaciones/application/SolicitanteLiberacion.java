package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Quién libera o consulta la bandeja de liberación: usuario, empresa activa (id y RUT) y funcionalidades del JWT. */
public record SolicitanteLiberacion(UUID usuarioId, UUID empresaId, Rut empresaRut, Set<String> funcionalidades) {

    public static final String FUNCIONALIDAD = "LIBERAR";

    public SolicitanteLiberacion {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(empresaId, "empresaId");
        Objects.requireNonNull(empresaRut, "empresaRut");
        funcionalidades = funcionalidades == null ? Set.of() : Set.copyOf(funcionalidades);
    }

    /** RN-07: LIBERAR en la empresa activa. Delegados y apoderados por igual (F4). */
    public boolean puedeLiberar() {
        return funcionalidades.contains(FUNCIONALIDAD);
    }
}
