package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RutTest {

    @Test
    void aceptaRutValidoYDejaElDvEnMayuscula() {
        assertThat(new Rut("76543210-3").valor()).isEqualTo("76543210-3");
        assertThat(new Rut("10000013-k").valor()).isEqualTo("10000013-K");
        assertThat(new Rut("1234567-4").valor()).isEqualTo("1234567-4");
    }

    @ParameterizedTest
    @ValueSource(strings = {"76543210-9", "76.543.210-3", "765432103", "76543210-", "ABCDEFGH-1", "", " 76543210-3",
        "076543210-3", "123456789-0", "76543210-X"})
    void rechazaRutInvalidoRN01(String rut) {
        assertThat(Rut.esValido(rut)).isFalse();
        assertThatThrownBy(() -> new Rut(rut)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nuloEsInvalido() {
        assertThat(Rut.esValido(null)).isFalse();
    }
}
