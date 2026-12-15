package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.persistence;

import cl.bancoaustral.tav.simfirmaspoderes.application.DetalleGrupo;
import cl.bancoaustral.tav.simfirmaspoderes.application.port.out.GrupoPoderRepositoryPort;
import cl.bancoaustral.tav.simfirmaspoderes.domain.GrupoPoder;
import cl.bancoaustral.tav.simfirmaspoderes.domain.Rut;
import cl.bancoaustral.tav.simfirmaspoderes.domain.RutInvalidoException;
import cl.bancoaustral.tav.simfirmaspoderes.domain.TipoGrupo;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class GrupoPoderRepositoryAdapter implements GrupoPoderRepositoryPort {

    private static final Logger log = LoggerFactory.getLogger(GrupoPoderRepositoryAdapter.class);

    private final GrupoPoderJpaRepository repositorio;

    GrupoPoderRepositoryAdapter(GrupoPoderJpaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    @Transactional(readOnly = true)
    public List<GrupoPoder> porCuenta(String cuenta) {
        return repositorio.porCuentaConMiembros(cuenta).stream()
                .map(GrupoPoderRepositoryAdapter::aDominioSiEsValido)
                .flatMap(Optional::stream)
                .toList();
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

    /**
     * Un grupo que no cumple las invariantes del dominio (sin miembros, con un RUT inválido o con un tipo
     * desconocido) se descarta con WARN y no rompe la evaluación del resto de la cuenta. La BD no puede imponer
     * "al menos un miembro" (revisión adversarial HU-12b, hallazgo 1).
     */
    private static Optional<GrupoPoder> aDominioSiEsValido(GrupoPoderJpaEntity g) {
        try {
            return Optional.of(aDominio(g));
        } catch (IllegalArgumentException | RutInvalidoException e) {
            log.warn("Grupo de poder descartado por datos inválidos: id={} motivo={}", g.getId(), e.getMessage());
            return Optional.empty();
        }
    }

    private static GrupoPoder aDominio(GrupoPoderJpaEntity g) {
        return new GrupoPoder(g.getId(), g.getCuenta(), g.getRutEmpresa(), g.getNombre(), TipoGrupo.valueOf(g.getTipo()),
                g.getMontoLimite(), g.isVigente(),
                g.getMiembros().stream().map(m -> new Rut(m.getRutApoderado())).collect(Collectors.toSet()));
    }
}
