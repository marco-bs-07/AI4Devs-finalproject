package cl.bancoaustral.tav.msoperaciones.application;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Quién anula (HU-07): usuario, empresa activa y funcionalidades del JWT. */
public record SolicitanteAnulacion(UUID usuarioId, UUID empresaId, Set<String> funcionalidades) {

    public static final String FUNCIONALIDAD = "ANULAR";

    public SolicitanteAnulacion {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(empresaId, "empresaId");
        funcionalidades = funcionalidades == null ? Set.of() : Set.copyOf(funcionalidades);
    }

    /** RN-07 y D4: ANULAR en la empresa activa, aunque no haya registrado la operación. */
    public boolean puedeAnular() {
        return funcionalidades.contains(FUNCIONALIDAD);
    }
}
