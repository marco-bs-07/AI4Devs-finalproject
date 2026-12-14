package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.CuentaRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.SimuladorTimeoutPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.TransaccionPort;
import cl.bancoaustral.tav.simcorecuentas.domain.CargoInconsistenteException;
import cl.bancoaustral.tav.simcorecuentas.domain.CargoReversadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.CoreSinRespuestaException;
import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.CuentaNoEncontradaException;
import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import cl.bancoaustral.tav.simcorecuentas.domain.MovimientoDuplicadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.ResultadoCargo;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * POST /cargos, idempotente por idOperacion (readme §2.2, RN-18, RN-19). Orden de comprobaciones de la spec
 * HU-12a: cuenta (404) → repetición (OK guardado / 409) → timeout forzado (504, sin cargo) → con la operación
 * y la fila bloqueadas: repetición otra vez, evaluación y movimiento.
 */
public class CargarUseCase {

    private static final Logger log = LoggerFactory.getLogger(CargarUseCase.class);

    private final CuentaRepositoryPort cuentas;
    private final MovimientoRepositoryPort movimientos;
    private final TransaccionPort transaccion;
    private final SimuladorTimeoutPort timeout;
    private final Clock reloj;

    public CargarUseCase(CuentaRepositoryPort cuentas, MovimientoRepositoryPort movimientos,
            TransaccionPort transaccion, SimuladorTimeoutPort timeout, Clock reloj) {
        this.cuentas = cuentas;
        this.movimientos = movimientos;
        this.transaccion = transaccion;
        this.timeout = timeout;
        this.reloj = reloj;
    }

    public RespuestaCargo ejecutar(ComandoCargo comando) {
        Cuenta cuenta = cuentas.porNumero(comando.cuenta()).orElseThrow(CuentaNoEncontradaException::new);
        Optional<RespuestaCargo> repetido = repeticion(comando);
        if (repetido.isPresent()) {
            return repetido.get();
        }
        if (cuenta.simularTimeout()) {
            // La espera va fuera de la transacción: no retiene el bloqueo de la fila (spec HU-12a)
            timeout.esperar();
            log.info("Cargo {} sobre {}: timeout simulado, no se aplica", comando.idOperacion(),
                    Cuenta.enmascarar(comando.cuenta()));
            throw new CoreSinRespuestaException();
        }
        try {
            return transaccion.ejecutar(() -> cargarConBloqueo(comando));
        } catch (MovimientoDuplicadoException e) {
            // Carrera con el mismo idOperacion en otra cuenta: la transacción quedó abortada; se reevalúa fuera
            return repeticion(comando).orElseThrow(() -> e);
        }
    }

    private RespuestaCargo cargarConBloqueo(ComandoCargo comando) {
        // Primero la operación y después la cuenta, en el mismo orden que la reversa: sin interbloqueos
        movimientos.bloquearOperacion(comando.idOperacion());
        Cuenta cuenta = cuentas.bloquearParaActualizar(comando.cuenta()).orElseThrow(CuentaNoEncontradaException::new);
        Optional<RespuestaCargo> repetido = repeticion(comando);
        if (repetido.isPresent()) {
            return repetido.get();
        }
        ResultadoCargo resultado = cuenta.evaluarCargo(comando.monto());
        if (resultado != ResultadoCargo.OK) {
            log.info("Cargo {} sobre {}: {}", comando.idOperacion(), Cuenta.enmascarar(comando.cuenta()), resultado);
            return new RespuestaCargo(comando.idOperacion(), resultado, null);
        }
        Cuenta cargada = cuenta.cargar(comando.monto());
        cuentas.actualizarSaldo(cargada);
        movimientos.registrar(new Movimiento(UUID.randomUUID(), cuenta.numero(), comando.idOperacion(),
                TipoMovimiento.CARGO, comando.monto(), cargada.saldo(), reloj.instant()));
        log.info("Cargo {} sobre {}: OK", comando.idOperacion(), Cuenta.enmascarar(comando.cuenta()));
        return new RespuestaCargo(comando.idOperacion(), ResultadoCargo.OK, cargada.saldo());
    }

    /** Si la operación ya tiene cargo: misma cuenta y monto → el resultado guardado; si no, 409. */
    private Optional<RespuestaCargo> repeticion(ComandoCargo comando) {
        List<Movimiento> previos = movimientos.porOperacion(comando.idOperacion());
        Optional<Movimiento> cargo = previos.stream().filter(m -> m.tipo() == TipoMovimiento.CARGO).findFirst();
        if (cargo.isEmpty()) {
            if (movimientos.reversadaSinCargo(comando.idOperacion())) {
                // La reversa llegó antes (timeout del cliente): ms-operaciones ya dio la operación por rechazada
                throw new CargoReversadoException();
            }
            return Optional.empty();
        }
        Movimiento m = cargo.get();
        if (!m.cuentaNumero().equals(comando.cuenta()) || m.monto() != comando.monto()) {
            throw new CargoInconsistenteException();
        }
        if (previos.stream().anyMatch(p -> p.tipo() == TipoMovimiento.REVERSA)) {
            throw new CargoReversadoException();
        }
        return Optional.of(new RespuestaCargo(comando.idOperacion(), ResultadoCargo.OK, m.saldoResultante()));
    }
}
