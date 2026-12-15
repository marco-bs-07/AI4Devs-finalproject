package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import cl.bancoaustral.tav.simfirmaspoderes.application.DetalleGrupo;
import cl.bancoaustral.tav.simfirmaspoderes.domain.TipoGrupo;
import java.util.List;

public record GrupoResponse(String nombre, TipoGrupo tipo, long montoLimite, boolean vigente, List<Miembro> miembros) {

    public record Miembro(String rut, String nombre) {}

    static GrupoResponse de(DetalleGrupo g) {
        return new GrupoResponse(g.nombre(), g.tipo(), g.montoLimite(), g.vigente(),
                g.miembros().stream().map(m -> new Miembro(m.rut(), m.nombre())).toList());
    }
}
