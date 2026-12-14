package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.CuentaRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.SimuladorTimeoutPort;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.TransaccionPort;
import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.EstadoCuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import cl.bancoaustral.tav.simcorecuentas.domain.MovimientoDuplicadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.Rut;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Puertos en memoria para los tests unitarios de los casos de uso (sin Spring ni BD). */
class CoreEnMemoria implements CuentaRepositoryPort, MovimientoRepositoryPort, TransaccionPort, SimuladorTimeoutPort {

    static final Clock RELOJ = Clock.fixed(Instant.parse("2026-12-14T13:00:00Z"), ZoneId.of("America/Santiago"));

    final Map<String, Cuenta> cuentas = new LinkedHashMap<>();
    final List<Movimiento> movimientos = new ArrayList<>();
    final java.util.Set<UUID> reversasSinCargo = new java.util.HashSet<>();
    final List<UUID> operacionesBloqueadas = new ArrayList<>();
    /** Secuencia de bloqueos tomados (operación y cuenta), para comprobar el orden. */
    final List<String> bloqueos = new ArrayList<>();
    int esperas;
    int transacciones;
    /** Simula que otra transacción confirmó este movimiento justo antes del INSERT (carrera con el UNIQUE). */
    Movimiento carreraEnRegistrar;
    private Movimiento confirmadoPorOtro;

    CoreEnMemoria() {
        Rut robles = new Rut("76123456-0");
        agregar(new Cuenta("0011223344", robles, "CLP", 2_000_000_000L, EstadoCuenta.ACTIVA, false));
        agregar(new Cuenta("0011223345", robles, "CLP", 1_000_000L, EstadoCuenta.ACTIVA, false));
        agregar(new Cuenta("0011223346", robles, "CLP", 500_000_000L, EstadoCuenta.BLOQUEADA, false));
        agregar(new Cuenta("0011223347", robles, "CLP", 500_000_000L, EstadoCuenta.ACTIVA, true));
        agregar(new Cuenta("0022334455", new Rut("77654321-7"), "CLP", 300_000_000L, EstadoCuenta.ACTIVA, false));
    }

    void agregar(Cuenta c) {
        cuentas.put(c.numero(), c);
    }

    long saldo(String numero) {
        return cuentas.get(numero).saldo();
    }

    @Override
    public List<Cuenta> porTitular(Rut rutTitular) {
        return cuentas.values().stream().filter(c -> c.rutTitular().equals(rutTitular)).toList();
    }

    @Override
    public Optional<Cuenta> porNumero(String numero) {
        return Optional.ofNullable(cuentas.get(numero));
    }

    @Override
    public Optional<Cuenta> bloquearParaActualizar(String numero) {
        bloqueos.add("cuenta");
        return porNumero(numero);
    }

    @Override
    public void actualizarSaldo(Cuenta cuenta) {
        cuentas.put(cuenta.numero(), cuenta);
    }

    @Override
    public List<Movimiento> porOperacion(UUID idOperacion) {
        return movimientos.stream().filter(m -> m.idOperacion().equals(idOperacion)).toList();
    }

    @Override
    public void registrar(Movimiento movimiento) {
        if (carreraEnRegistrar != null) {
            confirmadoPorOtro = carreraEnRegistrar;
            carreraEnRegistrar = null;
            throw new MovimientoDuplicadoException();
        }
        if (movimientos.stream().anyMatch(m -> m.idOperacion().equals(movimiento.idOperacion())
                && m.tipo() == movimiento.tipo())) {
            throw new MovimientoDuplicadoException();
        }
        movimientos.add(movimiento);
    }

    @Override
    public void bloquearOperacion(UUID idOperacion) {
        operacionesBloqueadas.add(idOperacion);
        bloqueos.add("operacion");
    }

    @Override
    public boolean reversadaSinCargo(UUID idOperacion) {
        return reversasSinCargo.contains(idOperacion);
    }

    @Override
    public void registrarReversaSinCargo(UUID idOperacion, Instant cuando) {
        reversasSinCargo.add(idOperacion);
    }

    @Override
    public <T> T ejecutar(Supplier<T> bloque) {
        transacciones++;
        // Rollback simple: si el bloque falla, se restauran las cuentas y los movimientos
        var copiaCuentas = new LinkedHashMap<>(cuentas);
        var copiaMovimientos = new ArrayList<>(movimientos);
        try {
            return bloque.get();
        } catch (RuntimeException e) {
            cuentas.clear();
            cuentas.putAll(copiaCuentas);
            movimientos.clear();
            movimientos.addAll(copiaMovimientos);
            if (confirmadoPorOtro != null) {
                // Lo confirmó otra transacción: sobrevive al rollback de esta
                movimientos.add(confirmadoPorOtro);
                confirmadoPorOtro = null;
            }
            throw e;
        }
    }

    @Override
    public void esperar() {
        esperas++;
    }
}
