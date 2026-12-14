package cl.bancoaustral.tav.simcorecuentas.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** T2: evaluación del cargo (RN-18). */
class CuentaTest {

    static Cuenta cuenta(long saldo, EstadoCuenta estado) {
        return new Cuenta("0011223344", new Rut("76123456-0"), "CLP", saldo, estado, false);
    }

    @Test
    void cargoConSaldoSuficienteEsOk() {
        assertThat(cuenta(1_000, EstadoCuenta.ACTIVA).evaluarCargo(999)).isEqualTo(ResultadoCargo.OK);
    }

    @Test
    void montoIgualAlSaldoEsOkYLaCuentaQuedaEnCero() {
        Cuenta c = cuenta(1_000, EstadoCuenta.ACTIVA);
        assertThat(c.evaluarCargo(1_000)).isEqualTo(ResultadoCargo.OK);
        assertThat(c.cargar(1_000).saldo()).isZero();
    }

    @Test
    void unPesoMasQueElSaldoEsSaldoInsuficiente() {
        assertThat(cuenta(1_000, EstadoCuenta.ACTIVA).evaluarCargo(1_001)).isEqualTo(ResultadoCargo.SALDO_INSUFICIENTE);
    }

    @Test
    void saldoCeroYMontoUnoEsSaldoInsuficiente() {
        assertThat(cuenta(0, EstadoCuenta.ACTIVA).evaluarCargo(1)).isEqualTo(ResultadoCargo.SALDO_INSUFICIENTE);
    }

    @Test
    void elBloqueoSeEvaluaAntesQueElSaldo() {
        assertThat(cuenta(0, EstadoCuenta.BLOQUEADA).evaluarCargo(1)).isEqualTo(ResultadoCargo.CUENTA_BLOQUEADA);
        assertThat(cuenta(1_000, EstadoCuenta.BLOQUEADA).evaluarCargo(1)).isEqualTo(ResultadoCargo.CUENTA_BLOQUEADA);
    }

    @Test
    void noSePuedeCargarSiLaEvaluacionNoEsOk() {
        assertThatThrownBy(() -> cuenta(10, EstadoCuenta.ACTIVA).cargar(11)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cuenta(10, EstadoCuenta.BLOQUEADA).cargar(1)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void elAbonoDeUnaReversaSePermiteAunqueLaCuentaEsteBloqueada() {
        assertThat(cuenta(10, EstadoCuenta.BLOQUEADA).abonar(5).saldo()).isEqualTo(15);
    }

    @Test
    void montosNoPositivosSonInvalidos() {
        assertThatThrownBy(() -> cuenta(10, EstadoCuenta.ACTIVA).evaluarCargo(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cuenta(10, EstadoCuenta.ACTIVA).abonar(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cuenta(-1, EstadoCuenta.ACTIVA)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void enmascaraDejandoLosUltimosCuatroDigitos() {
        assertThat(Cuenta.enmascarar("0011223344")).isEqualTo("****3344");
        assertThat(Cuenta.enmascarar("12")).isEqualTo("****12");
    }
}
