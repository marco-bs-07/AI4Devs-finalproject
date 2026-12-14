package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.CuentaRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.TransaccionPort;
import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.CuentaNoEncontradaException;
import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import cl.bancoaustral.tav.simcorecuentas.domain.MovimientoDuplicadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.ResultadoReversa;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * POST /cargos/{idOperacion}/reversa, idempotente (readme §2.2, RN-19). Sin cargo → NO_APLICA, y queda una
 * marca para que un cargo posterior de la operación se rechace. No mira el estado de la cuenta (decisión 4) ni
 * simula timeout.
 */
public class ReversarCargoUseCase {

    private static final Logger log = LoggerFactory.getLogger(ReversarCargoUseCase.class);

    private final CuentaRepositoryPort cuentas;
    private final MovimientoRepositoryPort movimientos;
    private final TransaccionPort transaccion;
    private final Clock reloj;

    public ReversarCargoUseCase(CuentaRepositoryPort cuentas, MovimientoRepositoryPort movimientos,
            TransaccionPort transaccion, Clock reloj) {
        this.cuentas = cuentas;
        this.movimientos = movimientos;
        this.transaccion = transaccion;
        this.reloj = reloj;
    }

    public RespuestaReversa ejecutar(UUID idOperacion) {
        try {
            return transaccion.ejecutar(() -> reversar(idOperacion));
        } catch (MovimientoDuplicadoException e) {
            return transaccion.ejecutar(() -> reversar(idOperacion));
        }
    }

    private RespuestaReversa reversar(UUID idOperacion) {
        // Si hay un cargo de esta operación en vuelo, se espera a que termine (hallazgo 1 de la revisión)
        movimientos.bloquearOperacion(idOperacion);
        Optional<Movimiento> cargo = buscar(movimientos.porOperacion(idOperacion), TipoMovimiento.CARGO);
        if (cargo.isEmpty()) {
            if (!movimientos.reversadaSinCargo(idOperacion)) {
                movimientos.registrarReversaSinCargo(idOperacion, reloj.instant());
            }
            log.info("Reversa {}: NO_APLICA (sin cargo; un cargo posterior se rechazará)", idOperacion);
            return new RespuestaReversa(idOperacion, ResultadoReversa.NO_APLICA, null);
        }
        Cuenta cuenta = cuentas.bloquearParaActualizar(cargo.get().cuentaNumero())
                .orElseThrow(CuentaNoEncontradaException::new);
        // Relectura con la fila bloqueada: dos reversas simultáneas no abonan dos veces
        Optional<Movimiento> reversa = buscar(movimientos.porOperacion(idOperacion), TipoMovimiento.REVERSA);
        if (reversa.isPresent()) {
            return new RespuestaReversa(idOperacion, ResultadoReversa.REVERSADA, reversa.get().saldoResultante());
        }
        Cuenta abonada = cuenta.abonar(cargo.get().monto());
        cuentas.actualizarSaldo(abonada);
        movimientos.registrar(new Movimiento(UUID.randomUUID(), cuenta.numero(), idOperacion,
                TipoMovimiento.REVERSA, cargo.get().monto(), abonada.saldo(), reloj.instant()));
        log.info("Reversa {} sobre {}: REVERSADA", idOperacion, Cuenta.enmascarar(cuenta.numero()));
        return new RespuestaReversa(idOperacion, ResultadoReversa.REVERSADA, abonada.saldo());
    }

    private static Optional<Movimiento> buscar(List<Movimiento> lista, TipoMovimiento tipo) {
        return lista.stream().filter(m -> m.tipo() == tipo).findFirst();
    }
}
