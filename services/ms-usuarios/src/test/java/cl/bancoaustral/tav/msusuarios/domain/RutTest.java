package cl.bancoaustral.tav.msusuarios.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** RN-01. Mismos vectores que bff/test/rut.test.ts y frontend rut.validator.spec.ts. */
class RutTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
        "12.345.678-5   | 12345678-5",
        "12345678-5     | 12345678-5",
        "76.123.456-0   | 76123456-0",
        "9.876.543-3    | 9876543-3",
        "012.345.678-5  | 12345678-5",
        "'  12345678-5 '| 12345678-5",
        "10.000.013-K   | 10000013-K",
        "10000013-k     | 10000013-K",
        "10.000.004-0   | 10000004-0"
    })
    void aceptaYNormaliza(String entrada, String normalizado) {
        assertThat(Rut.de(entrada).normalizado()).isEqualTo(normalizado);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12.345.678-9", "12345678", "12 345 678-5", "abc", "-5", "123456789-0", "0-0",
            "10000013-1", "76.123.456-K"})
    void rechazaInvalidos(String entrada) {
        assertThatThrownBy(() -> Rut.de(entrada)).isInstanceOf(RutInvalidoException.class);
        assertThat(Rut.esValido(entrada)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"12345678, 5", "10000013, K", "10000004, 0", "76123456, 0", "11111111, 1"})
    void calculaElDigitoVerificadorModulo11(int numero, char esperado) {
        assertThat(Rut.digitoVerificador(numero)).isEqualTo(esperado);
    }
}
