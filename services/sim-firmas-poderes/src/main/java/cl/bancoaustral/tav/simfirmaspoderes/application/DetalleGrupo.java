package cl.bancoaustral.tav.simfirmaspoderes.application;

import cl.bancoaustral.tav.simfirmaspoderes.domain.TipoGrupo;
import java.util.List;

/** Vista de consulta de un grupo (GET /poderes/cuentas/{cuenta}). */
public record DetalleGrupo(String nombre, TipoGrupo tipo, long montoLimite, boolean vigente, List<Miembro> miembros) {

    public DetalleGrupo {
        miembros = List.copyOf(miembros);
    }

    public record Miembro(String rut, String nombre) {}
}
