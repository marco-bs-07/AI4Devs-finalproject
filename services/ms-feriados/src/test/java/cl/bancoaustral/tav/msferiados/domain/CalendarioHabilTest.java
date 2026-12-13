package cl.bancoaustral.tav.msferiados.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** T1 · RN-05: de lunes a viernes y no feriado. */
class CalendarioHabilTest {

    @ParameterizedTest(name = "{0} feriado={1} → {2}")
    @CsvSource({
            "2026-09-18, true,  FERIADO",       // viernes feriado
            "2026-04-04, true,  FERIADO",       // Sábado Santo: feriado en sábado se informa como FERIADO
            "2027-05-01, true,  FERIADO",       // sábado
            "2026-06-21, true,  FERIADO",       // domingo
            "2027-09-19, true,  FERIADO",       // domingo
            "2026-10-17, false, FIN_DE_SEMANA", // sábado sin feriado
            "2026-10-18, false, FIN_DE_SEMANA", // domingo sin feriado
            "2026-09-06, false, FIN_DE_SEMANA", // domingo del cambio de hora en Chile: sin excepción
    })
    void diasNoHabiles(LocalDate fecha, boolean esFeriado, MotivoNoHabil motivo) {
        DiaHabil dia = CalendarioHabil.evaluar(fecha, esFeriado);

        assertThat(dia.habil()).isFalse();
        assertThat(dia.motivo()).contains(motivo);
        assertThat(dia.fecha()).isEqualTo(fecha);
    }

    @ParameterizedTest
    @CsvSource({"2026-10-19", "2026-10-23", "2027-12-30"}) // lunes, viernes, jueves
    void diaDeSemanaSinFeriadoEsHabil(LocalDate fecha) {
        assertThat(CalendarioHabil.evaluar(fecha, false)).isEqualTo(new DiaHabil(fecha, true, Optional.empty()));
    }
}
