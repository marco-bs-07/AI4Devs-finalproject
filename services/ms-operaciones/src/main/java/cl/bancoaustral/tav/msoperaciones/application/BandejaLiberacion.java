package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort.SaldoCuenta;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.util.List;

/**
 * Bandeja de liberación (spec HU-05): aviso de corte, saldos de todas las cuentas de la empresa (nulo si el core no
 * respondió) y las operaciones con su marca de liberable ahora.
 */
public record BandejaLiberacion(boolean corteHorario, List<SaldoCuenta> saldos, List<Liberable> operaciones) {

    public record Liberable(Operacion operacion, boolean liberableAhora) {}

    public BandejaLiberacion {
        saldos = saldos == null ? null : List.copyOf(saldos);
        operaciones = List.copyOf(operaciones);
    }
}
