package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import java.util.Set;

/** Cuentas corrientes de una empresa en el core (sim-core-cuentas, GET /cuentas?rutTitular=). */
public interface CuentasPort {

    /**
     * @return los números de cuenta del titular (vacío si no tiene).
     * @throws cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException si el servicio no responde
     */
    Set<String> cuentasDe(Rut rutTitular);
}
