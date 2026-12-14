package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.CuentaRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.Rut;
import java.util.Comparator;
import java.util.List;

/** GET /cuentas?rutTitular=: cuentas de un titular ordenadas por número. No valida pertenencia (spec HU-12a). */
public class ListarCuentasUseCase {

    private final CuentaRepositoryPort cuentas;

    public ListarCuentasUseCase(CuentaRepositoryPort cuentas) {
        this.cuentas = cuentas;
    }

    public List<Cuenta> ejecutar(String rutTitular) {
        return cuentas.porTitular(new Rut(rutTitular)).stream()
                .sorted(Comparator.comparing(Cuenta::numero))
                .toList();
    }
}
