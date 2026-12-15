package cl.bancoaustral.tav.simfirmaspoderes.application;

import cl.bancoaustral.tav.simfirmaspoderes.application.port.out.GrupoPoderRepositoryPort;
import java.util.Comparator;
import java.util.List;

/**
 * GET /poderes/cuentas/{cuenta}: grupos ordenados por límite y nombre; miembros por el número del RUT (sin el DV),
 * no como texto. Sin grupos → [].
 */
public class ListarGruposUseCase {

    private final GrupoPoderRepositoryPort grupos;

    public ListarGruposUseCase(GrupoPoderRepositoryPort grupos) {
        this.grupos = grupos;
    }

    public List<DetalleGrupo> ejecutar(String cuenta) {
        return grupos.detallePorCuenta(cuenta).stream()
                .map(g -> new DetalleGrupo(g.nombre(), g.tipo(), g.montoLimite(), g.vigente(),
                        g.miembros().stream().sorted(Comparator.comparingLong(ListarGruposUseCase::numeroRut)).toList()))
                .sorted(Comparator.comparingLong(DetalleGrupo::montoLimite).thenComparing(DetalleGrupo::nombre))
                .toList();
    }

    private static long numeroRut(DetalleGrupo.Miembro miembro) {
        String rut = miembro.rut();
        int guion = rut.indexOf('-');
        try {
            return Long.parseLong(guion < 0 ? rut : rut.substring(0, guion));
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
        }
    }
}
