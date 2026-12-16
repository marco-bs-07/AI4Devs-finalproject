package cl.bancoaustral.tav.msoperaciones.application;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Quién consulta: usuario, empresa activa y funcionalidades del JWT interno (HU-06). */
public record SolicitanteConsulta(UUID usuarioId, UUID empresaId, Set<String> funcionalidades) {

    public static final String FUNCIONALIDAD = "CONSULTAR";

    public SolicitanteConsulta {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(empresaId, "empresaId");
        funcionalidades = funcionalidades == null ? Set.of() : Set.copyOf(funcionalidades);
    }

    /** RN-07: CONSULTAR en la empresa activa, delegado o apoderado. */
    public boolean puedeConsultar() {
        return funcionalidades.contains(FUNCIONALIDAD);
    }
}
