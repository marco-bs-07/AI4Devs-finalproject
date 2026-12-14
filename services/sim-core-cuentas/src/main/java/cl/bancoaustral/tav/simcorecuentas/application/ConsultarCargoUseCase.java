package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.domain.CargoNoEncontradoException;
import cl.bancoaustral.tav.simcorecuentas.domain.EstadoCargo;
import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** GET /cargos/{idOperacion}, para la conciliación. El estado se deriva de los movimientos (spec HU-12a). */
public class ConsultarCargoUseCase {

    private final MovimientoRepositoryPort movimientos;

    public ConsultarCargoUseCase(MovimientoRepositoryPort movimientos) {
        this.movimientos = movimientos;
    }

    public DetalleCargo ejecutar(UUID idOperacion) {
        List<Movimiento> lista = movimientos.porOperacion(idOperacion);
        Movimiento cargo = lista.stream().filter(m -> m.tipo() == TipoMovimiento.CARGO).findFirst()
                .orElseThrow(CargoNoEncontradoException::new);
        Optional<Movimiento> reversa = lista.stream().filter(m -> m.tipo() == TipoMovimiento.REVERSA).findFirst();
        return new DetalleCargo(idOperacion, cargo.cuentaNumero(), cargo.monto(),
                reversa.isPresent() ? EstadoCargo.REVERSADO : EstadoCargo.APLICADO, cargo.creadoEn(),
                reversa.map(Movimiento::creadoEn).orElse(null));
    }
}
