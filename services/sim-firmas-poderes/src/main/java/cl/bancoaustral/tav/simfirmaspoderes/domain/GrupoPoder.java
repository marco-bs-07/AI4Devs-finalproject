package cl.bancoaustral.tav.simfirmaspoderes.domain;

import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Grupo de apoderados de una cuenta cargo, con un monto límite por operación (readme §3, {@code poderes.grupo_poder}).
 * {@code rutEmpresa} es informativo: la evaluación filtra solo por cuenta (spec HU-12b).
 */
public record GrupoPoder(
        UUID id,
        String cuenta,
        String rutEmpresa,
        String nombre,
        TipoGrupo tipo,
        long montoLimite,
        boolean vigente,
        Set<Rut> miembros) {

    public GrupoPoder {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(cuenta, "cuenta");
        Objects.requireNonNull(tipo, "tipo");
        if (nombre == null || nombre.isBlank()) {
            throw new IllegalArgumentException("El grupo debe tener nombre");
        }
        if (montoLimite <= 0) {
            throw new IllegalArgumentException("El monto límite debe ser mayor que cero");
        }
        if (miembros == null || miembros.isEmpty()) {
            throw new IllegalArgumentException("El grupo debe tener al menos un miembro");
        }
        miembros = Set.copyOf(miembros);
    }

    public boolean incluye(Rut rut) {
        return miembros.contains(rut);
    }

    /** El límite cubre el monto: límite ≥ monto. */
    public boolean cubre(long monto) {
        return montoLimite >= monto;
    }

    /** INDIVIDUAL: firmó alguno de sus miembros. CONJUNTO: firmaron todos. */
    public boolean completoCon(Collection<Rut> firmantes) {
        return switch (tipo) {
            case INDIVIDUAL -> miembros.stream().anyMatch(firmantes::contains);
            case CONJUNTO -> firmantes.containsAll(miembros);
        };
    }
}
