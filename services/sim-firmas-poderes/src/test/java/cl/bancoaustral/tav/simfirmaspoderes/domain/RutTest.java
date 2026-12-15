package cl.bancoaustral.tav.simfirmaspoderes.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** T1 / T1b de la spec HU-12b: formato del sistema, sin puntos, con guion y cuerpo de 1 a 8 dígitos. */
class RutTest {

    @ParameterizedTest
    @ValueSource(strings = {"76123456-0", "77654321-7", "12345678-5", "10000013-K", "1-9", "9876543-3", "13579246-2", "15975346-8", "16482937-5", "18765432-7"})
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
