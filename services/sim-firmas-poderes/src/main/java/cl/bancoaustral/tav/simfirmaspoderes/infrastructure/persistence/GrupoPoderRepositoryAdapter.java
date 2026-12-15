package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.persistence;

import cl.bancoaustral.tav.simfirmaspoderes.application.DetalleGrupo;
import cl.bancoaustral.tav.simfirmaspoderes.application.port.out.GrupoPoderRepositoryPort;
import cl.bancoaustral.tav.simfirmaspoderes.domain.GrupoPoder;
import cl.bancoaustral.tav.simfirmaspoderes.domain.Rut;
import cl.bancoaustral.tav.simfirmaspoderes.domain.TipoGrupo;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class GrupoPoderRepositoryAdapter implements GrupoPoderRepositoryPort {

    private final GrupoPoderJpaRepository repositorio;

    GrupoPoderRepositoryAdapter(GrupoPoderJpaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    @Transactional(readOnly = true)
    public List<GrupoPoder> porCuenta(String cuenta) {
        return repositorio.porCuentaConMiembros(cuenta).stream().map(GrupoPoderRepositoryAdapter::aDominio).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DetalleGrupo> detallePorCuenta(String cuenta) {
        return repositorio.porCuentaConMiembros(cuenta).stream()
                .map(g -> new DetalleGrupo(g.getNombre(), TipoGrupo.valueOf(g.getTipo()), g.getMontoLimite(),
                        g.isVigente(), g.getMiembros().stream()
                                .map(m -> new DetalleGrupo.Miembro(m.getRutApoderado(), m.getNombre()))
                                .toList()))
                .toList();
    }

    private static GrupoPoder aDominio(GrupoPoderJpaEntity g) {
        return new GrupoPoder(g.getId(), g.getCuenta(), g.getRutEmpresa(), g.getNombre(), TipoGrupo.valueOf(g.getTipo()),
                g.getMontoLimite(), g.isVigente(),
                g.getMiembros().stream().map(m -> new Rut(m.getRutApoderado())).collect(Collectors.toSet()));
    }
}
