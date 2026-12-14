package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MontoTest {

    @Test
    void aceptaDesdeUnPesoHastaElMaximoTecnicoRN03() {
        assertThat(new Monto(1).valor()).isEqualTo(1);
        assertThat(new Monto(5_000_000_000L).valor()).isEqualTo(5_000_000_000L);
        assertThat(new Monto(999_999_999_999_999L).valor()).isEqualTo(Monto.MAXIMO);
    }

    @Test
    void rechazaCeroNegativosYSobreElMaximo() {
        assertThatThrownBy(() -> new Monto(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Monto(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Monto(Monto.MAXIMO + 1)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Monto.esValido(0)).isFalse();
        assertThat(Monto.esValido(Monto.MAXIMO + 1)).isFalse();
    }
}
