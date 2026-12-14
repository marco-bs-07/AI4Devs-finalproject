package cl.bancoaustral.tav.simcorecuentas.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.simcorecuentas.domain.CargoInconsistenteException;
import cl.bancoaustral.tav.simcorecuentas.domain.CargoReversadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.CoreSinRespuestaException;
import cl.bancoaustral.tav.simcorecuentas.domain.CuentaNoEncontradaException;
import cl.bancoaustral.tav.simcorecuentas.domain.ResultadoCargo;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** T3 y T4 de la spec HU-12a. */
class CargarUseCaseTest {

    final CoreEnMemoria core = new CoreEnMemoria();
    final CargarUseCase cargar = new CargarUseCase(core, core, core, core, CoreEnMemoria.RELOJ);
    final ReversarCargoUseCase reversar = new ReversarCargoUseCase(core, core, core, CoreEnMemoria.RELOJ);

    static ComandoCargo cargo(UUID id, String cuenta, long monto) {
        return new ComandoCargo(id, cuenta, monto);
    }

    @Test
    void cargoOkDescuentaElSaldoYRegistraElMovimiento() {
        UUID x = UUID.randomUUID();

        RespuestaCargo r = cargar.ejecutar(cargo(x, "0011223344", 120_000_000L));

        assertThat(r).isEqualTo(new RespuestaCargo(x, ResultadoCargo.OK, 1_880_000_000L));
        assertThat(core.saldo("0011223344")).isEqualTo(1_880_000_000L);
        assertThat(core.porOperacion(x)).singleElement().satisfies(m -> {
            assertThat(m.tipo()).isEqualTo(TipoMovimiento.CARGO);
            assertThat(m.monto()).isEqualTo(120_000_000L);
            assertThat(m.saldoResultante()).isEqualTo(1_880_000_000L);
            assertThat(m.creadoEn()).isEqualTo(CoreEnMemoria.RELOJ.instant());
        });
    }

    @Test
    void repetirElCargoDevuelveElSaldoGuardadoYNoDescuentaDosVeces() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(cargo(x, "0011223344", 120_000_000L));
        cargar.ejecutar(cargo(UUID.randomUUID(), "0011223344", 80_000_000L));

        RespuestaCargo repetido = cargar.ejecutar(cargo(x, "0011223344", 120_000_000L));

        assertThat(repetido.resultado()).isEqualTo(ResultadoCargo.OK);
        assertThat(repetido.saldoResultante()).isEqualTo(1_880_000_000L);
        assertThat(core.saldo("0011223344")).isEqualTo(1_800_000_000L);
        assertThat(core.movimientos).hasSize(2);
    }

    @Test
    void mismaOperacionConOtroMontoUOtraCuentaEsInconsistente() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(cargo(x, "0011223344", 100L));

        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0011223344", 101L)))
                .isInstanceOf(CargoInconsistenteException.class);
        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0022334455", 100L)))
                .isInstanceOf(CargoInconsistenteException.class);
        assertThat(core.saldo("0011223344")).isEqualTo(2_000_000_000L - 100L);
        assertThat(core.saldo("0022334455")).isEqualTo(300_000_000L);
    }

    @Test
    void cargoDeUnaOperacionYaReversadaEs409() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(cargo(x, "0011223344", 100L));
        reversar.ejecutar(x);

        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0011223344", 100L)))
                .isInstanceOf(CargoReversadoException.class);
        assertThat(core.saldo("0011223344")).isEqualTo(2_000_000_000L);
    }

    @Test
    void saldoInsuficienteNoDejaMovimientoNiCambiaElSaldo() {
        RespuestaCargo r = cargar.ejecutar(cargo(UUID.randomUUID(), "0011223345", 10_000_000L));

        assertThat(r.resultado()).isEqualTo(ResultadoCargo.SALDO_INSUFICIENTE);
        assertThat(r.saldoResultante()).isNull();
        assertThat(core.saldo("0011223345")).isEqualTo(1_000_000L);
        assertThat(core.movimientos).isEmpty();
    }

    @Test
    void cuentaBloqueadaNoDejaMovimiento() {
        RespuestaCargo r = cargar.ejecutar(cargo(UUID.randomUUID(), "0011223346", 1L));

        assertThat(r.resultado()).isEqualTo(ResultadoCargo.CUENTA_BLOQUEADA);
        assertThat(core.movimientos).isEmpty();
    }

    @Test
    void unCargoRechazadoSePuedeReintentarYVuelveAEvaluarse() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(cargo(x, "0011223345", 2_000_000L));
        core.agregar(core.cuentas.get("0011223345").abonar(5_000_000L));

        assertThat(cargar.ejecutar(cargo(x, "0011223345", 2_000_000L)).resultado()).isEqualTo(ResultadoCargo.OK);
    }

    @Test
    void cuentaInexistenteEs404() {
        assertThatThrownBy(() -> cargar.ejecutar(cargo(UUID.randomUUID(), "9999999999", 1L)))
                .isInstanceOf(CuentaNoEncontradaException.class);
        assertThat(core.esperas).isZero();
    }

    @Test
    void timeoutEsperaYNoAplicaElCargo() {
        UUID x = UUID.randomUUID();

        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0011223347", 1_000L)))
                .isInstanceOf(CoreSinRespuestaException.class);

        assertThat(core.esperas).isEqualTo(1);
        assertThat(core.transacciones).isZero();
        assertThat(core.saldo("0011223347")).isEqualTo(500_000_000L);
        assertThat(core.porOperacion(x)).isEmpty();
    }

    @Test
    void enLaCuentaDeTimeoutLaRepeticionInconsistenteRespondeSinEsperar() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(cargo(x, "0011223344", 100L));

        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0011223347", 100L)))
                .isInstanceOf(CargoInconsistenteException.class);
        assertThat(core.esperas).isZero();
    }

    @Test
    void cargoYReversaBloqueanLaOperacionAntesDeTocarLaCuenta() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(cargo(x, "0011223344", 100L));
        reversar.ejecutar(x);

        assertThat(core.operacionesBloqueadas).containsExactly(x, x);
        // Mismo orden en el cargo y en la reversa (operación → cuenta): sin interbloqueos
        assertThat(core.bloqueos).containsExactly("operacion", "cuenta", "operacion", "cuenta");
    }

    @Test
    void siLaReversaLlegoAntesUnCargoPosteriorEs409SinDescontar() {
        UUID x = UUID.randomUUID();
        assertThat(reversar.ejecutar(x).resultado()).isEqualTo(
                cl.bancoaustral.tav.simcorecuentas.domain.ResultadoReversa.NO_APLICA);

        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0011223344", 100L)))
                .isInstanceOf(CargoReversadoException.class);
        assertThat(core.saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(core.movimientos).isEmpty();
    }

    @Test
    void enLaCuentaDeTimeoutUnaOperacionYaReversadaRespondeSinEsperar() {
        UUID x = UUID.randomUUID();
        reversar.ejecutar(x);

        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0011223347", 100L)))
                .isInstanceOf(CargoReversadoException.class);
        assertThat(core.esperas).isZero();
    }

    @Test
    void carreraConElUniqueEnOtraCuentaSeReevaluaFueraDeLaTransaccionY409() {
        UUID x = UUID.randomUUID();
        core.carreraEnRegistrar = new cl.bancoaustral.tav.simcorecuentas.domain.Movimiento(UUID.randomUUID(),
                "0022334455", x, TipoMovimiento.CARGO, 100L, 299_999_900L, CoreEnMemoria.RELOJ.instant());

        assertThatThrownBy(() -> cargar.ejecutar(cargo(x, "0011223344", 100L)))
                .isInstanceOf(CargoInconsistenteException.class);

        assertThat(core.transacciones).isEqualTo(1);
        assertThat(core.saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(core.porOperacion(x)).singleElement().extracting(m -> m.cuentaNumero()).isEqualTo("0022334455");
    }

    @Test
    void carreraConElUniqueEnLaMismaCuentaDevuelveElCargoGuardado() {
        UUID x = UUID.randomUUID();
        core.carreraEnRegistrar = new cl.bancoaustral.tav.simcorecuentas.domain.Movimiento(UUID.randomUUID(),
                "0011223344", x, TipoMovimiento.CARGO, 100L, 1_999_999_900L, CoreEnMemoria.RELOJ.instant());

        RespuestaCargo r = cargar.ejecutar(cargo(x, "0011223344", 100L));

        assertThat(r).isEqualTo(new RespuestaCargo(x, ResultadoCargo.OK, 1_999_999_900L));
    }
}
