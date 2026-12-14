package cl.bancoaustral.tav.simcorecuentas.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.simcorecuentas.domain.CargoNoEncontradoException;
import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.EstadoCargo;
import cl.bancoaustral.tav.simcorecuentas.domain.EstadoCuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.ResultadoReversa;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** T5 de la spec HU-12a, más la consulta del cargo y el listado de cuentas. */
class ReversarYConsultarCargoUseCaseTest {

    final CoreEnMemoria core = new CoreEnMemoria();
    final CargarUseCase cargar = new CargarUseCase(core, core, core, core, CoreEnMemoria.RELOJ);
    final ReversarCargoUseCase reversar = new ReversarCargoUseCase(core, core, core, CoreEnMemoria.RELOJ);
    final ConsultarCargoUseCase consultar = new ConsultarCargoUseCase(core);

    @Test
    void reversaDevuelveElSaldoYEsIdempotente() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(new ComandoCargo(x, "0011223344", 120_000_000L));

        RespuestaReversa primera = reversar.ejecutar(x);
        RespuestaReversa segunda = reversar.ejecutar(x);

        assertThat(primera).isEqualTo(new RespuestaReversa(x, ResultadoReversa.REVERSADA, 2_000_000_000L));
        assertThat(segunda).isEqualTo(primera);
        assertThat(core.saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(core.porOperacion(x)).extracting(m -> m.tipo())
                .containsExactly(TipoMovimiento.CARGO, TipoMovimiento.REVERSA);
    }

    @Test
    void reversaSinCargoEsNoAplicaConSaldoNulo() {
        UUID y = UUID.randomUUID();

        assertThat(reversar.ejecutar(y)).isEqualTo(new RespuestaReversa(y, ResultadoReversa.NO_APLICA, null));
        assertThat(reversar.ejecutar(y)).isEqualTo(new RespuestaReversa(y, ResultadoReversa.NO_APLICA, null));
        assertThat(core.movimientos).isEmpty();
        assertThat(core.reversasSinCargo).containsExactly(y);
    }

    @Test
    void reversaSePermiteAunqueLaCuentaSeHayaBloqueadoDespuesDelCargo() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(new ComandoCargo(x, "0011223344", 100L));
        Cuenta c = core.cuentas.get("0011223344");
        core.agregar(new Cuenta(c.numero(), c.rutTitular(), c.moneda(), c.saldo(), EstadoCuenta.BLOQUEADA, false));

        assertThat(reversar.ejecutar(x).resultado()).isEqualTo(ResultadoReversa.REVERSADA);
        assertThat(core.saldo("0011223344")).isEqualTo(2_000_000_000L);
    }

    @Test
    void consultaDelCargoPasaDeAplicadoAReversado() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(new ComandoCargo(x, "0011223344", 100L));

        DetalleCargo aplicado = consultar.ejecutar(x);
        assertThat(aplicado.estado()).isEqualTo(EstadoCargo.APLICADO);
        assertThat(aplicado.cuenta()).isEqualTo("0011223344");
        assertThat(aplicado.monto()).isEqualTo(100L);
        assertThat(aplicado.aplicadoEn()).isEqualTo(CoreEnMemoria.RELOJ.instant());
        assertThat(aplicado.reversadoEn()).isNull();

        reversar.ejecutar(x);
        DetalleCargo reversado = consultar.ejecutar(x);
        assertThat(reversado.estado()).isEqualTo(EstadoCargo.REVERSADO);
        assertThat(reversado.reversadoEn()).isEqualTo(CoreEnMemoria.RELOJ.instant());
    }

    @Test
    void consultaDeUnCargoRechazadoOInexistenteEs404() {
        UUID x = UUID.randomUUID();
        cargar.ejecutar(new ComandoCargo(x, "0011223345", 999_999_999L));

        assertThatThrownBy(() -> consultar.ejecutar(x)).isInstanceOf(CargoNoEncontradoException.class);
        assertThatThrownBy(() -> consultar.ejecutar(UUID.randomUUID())).isInstanceOf(CargoNoEncontradoException.class);
    }

    @Test
    void listarCuentasDevuelveLasDelTitularOrdenadas() {
        var listar = new ListarCuentasUseCase(core);

        assertThat(listar.ejecutar("76123456-0")).extracting(Cuenta::numero)
                .containsExactly("0011223344", "0011223345", "0011223346", "0011223347");
        assertThat(listar.ejecutar("77654321-7")).extracting(Cuenta::numero).containsExactly("0022334455");
        assertThat(listar.ejecutar("11111111-1")).isEmpty();
    }
}
