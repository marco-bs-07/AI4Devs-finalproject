package cl.bancoaustral.tav.simcorecuentas.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** T1 / T1b: formato del sistema, sin puntos y con guion (decisión 5 de la spec HU-12a). */
class RutTest {

    @ParameterizedTest
    @ValueSource(strings = {"76123456-0", "77654321-7", "12345678-5", "10000013-K", "1-9"})
    void aceptaRutsValidosEnElFormatoDelSistema(String valor) {
        assertThat(new Rut(valor).valor()).isEqualTo(valor);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"76.123.456-0", "761234560", "76123456-1", "10000013-k", " 76123456-0",
            "076123456-0", "76123456-", "-0", "123456789-0", "abc"})
    void rechazaOtrosFormatosODvIncorrecto(String valor) {
        assertThatThrownBy(() -> new Rut(valor)).isInstanceOf(RutInvalidoException.class);
    }

    @Test
    void digitoVerificadorCalculaKYCero() {
        assertThat(Rut.digitoVerificador(10000013)).isEqualTo('K');
        assertThat(Rut.digitoVerificador(76123456)).isEqualTo('0');
    }
}
