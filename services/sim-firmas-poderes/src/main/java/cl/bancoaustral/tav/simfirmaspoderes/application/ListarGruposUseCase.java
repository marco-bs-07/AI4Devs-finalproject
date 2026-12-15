package cl.bancoaustral.tav.simfirmaspoderes.application;

import cl.bancoaustral.tav.simfirmaspoderes.application.port.out.GrupoPoderRepositoryPort;
import java.util.Comparator;
import java.util.List;

/** GET /poderes/cuentas/{cuenta}: grupos ordenados por límite y nombre; miembros por RUT. Sin grupos → []. */
public class ListarGruposUseCase {

    private final GrupoPoderRepositoryPort grupos;

    public ListarGruposUseCase(GrupoPoderRepositoryPort grupos) {
        this.grupos = grupos;
    }

    public List<DetalleGrupo> ejecutar(String cuenta) {
        return grupos.detallePorCuenta(cuenta).stream()
                .map(g -> new DetalleGrupo(g.nombre(), g.tipo(), g.montoLimite(), g.vigente(),
                        g.miembros().stream().sorted(Comparator.comparing(DetalleGrupo.Miembro::rut)).toList()))
                .sorted(Comparator.comparingLong(DetalleGrupo::montoLimite).thenComparing(DetalleGrupo::nombre))
                .toList();
    }
}
