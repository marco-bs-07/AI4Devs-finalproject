package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.Firmante;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Quién firma o consulta la bandeja: usuario, RUT, empresa activa, tipo y funcionalidades del JWT interno. */
public record SolicitanteFirma(UUID usuarioId, Rut rut, UUID empresaId, String tipo, Set<String> funcionalidades) {

    public SolicitanteFirma {
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(rut, "rut");
        Objects.requireNonNull(empresaId, "empresaId");
        funcionalidades = funcionalidades == null ? Set.of() : Set.copyOf(funcionalidades);
    }

    /** RN-07 y RN-08: FIRMAR en la empresa activa y tipo APODERADO. */
    public boolean puedeFirmar() {
        return funcionalidades.contains(FirmarLoteUseCase.FUNCIONALIDAD) && "APODERADO".equals(tipo);
    }

    public Firmante firmante() {
        return new Firmante(usuarioId, rut);
    }
}
