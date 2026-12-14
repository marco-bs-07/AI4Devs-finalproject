package cl.bancoaustral.tav.msferiados.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** T2: rango inclusivo de como máximo 366 días contando ambos extremos. */
class RangoFechasTest {

    static final LocalDate D = LocalDate.of(2026, 1, 1);

    @Test
    void desdePosteriorAHastaEsInvalido() {
        assertThatThrownBy(() -> new RangoFechas(D.plusDays(1), D)).isInstanceOf(RangoInvalidoException.class);
    }

    @Test
    void trescientosSesentaYCincoDiasDeDiferenciaEsElMaximo() {
        assertThat(new RangoFechas(D, D.plusDays(365)).hasta()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThatThrownBy(() -> new RangoFechas(D, D.plusDays(366))).isInstanceOf(RangoInvalidoException.class);
    }

    @Test
    void unSoloDiaEsValidoYSusAniosSeEnumeran() {
        assertThat(new RangoFechas(D, D).anios()).containsExactly(2026);
        assertThat(new RangoFechas(LocalDate.of(2026, 12, 20), LocalDate.of(2027, 1, 4)).anios())
                .containsExactly(2026, 2027);
    }
}
