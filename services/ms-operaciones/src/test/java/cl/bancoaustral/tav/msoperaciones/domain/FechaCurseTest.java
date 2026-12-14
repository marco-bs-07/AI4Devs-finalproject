package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

class FechaCurseTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 14);

    @Test
    void aceptaDeHoyAHoyMas15RN04() {
        assertThat(FechaCurse.de(HOY, HOY).valor()).isEqualTo(HOY);
        assertThat(FechaCurse.de(HOY.plusDays(15), HOY).valor()).isEqualTo(HOY.plusDays(15));
    }

    @Test
    void rechazaFechaAnteriorAHoy() {
        assertThatThrownBy(() -> FechaCurse.de(HOY.minusDays(1), HOY)).isInstanceOf(FechaFueraDeRangoException.class);
    }

    @Test
    void rechazaFechaCursePosteriorAHoyMas15() {
        assertThatThrownBy(() -> FechaCurse.de(HOY.plusDays(16), HOY))
                .isInstanceOf(FechaFueraDeRangoException.class)
                .extracting(e -> ((FechaFueraDeRangoException) e).codigo()).isEqualTo("FECHA_FUERA_RANGO");
    }

    @Test
    void elRangoCruzaElCambioDeAnio() {
        LocalDate hoy = LocalDate.of(2026, 12, 28);
        assertThat(FechaCurse.de(LocalDate.of(2027, 1, 12), hoy).valor()).isEqualTo(LocalDate.of(2027, 1, 12));
        assertThatThrownBy(() -> FechaCurse.de(LocalDate.of(2027, 1, 13), hoy))
                .isInstanceOf(FechaFueraDeRangoException.class);
    }

    @Test
    void hoyEsLaFechaDeChileNoLaDeUtc() {
        // 2026-12-14T02:30Z = 13-12 a las 23:30 en Chile (verano, UTC-3)
        Clock reloj = Clock.fixed(Instant.parse("2026-12-14T02:30:00Z"), CHILE);
        LocalDate hoy = LocalDate.now(reloj);

        assertThat(hoy).isEqualTo(LocalDate.of(2026, 12, 13));
        assertThat(FechaCurse.de(LocalDate.of(2026, 12, 13), hoy).esHoy(hoy)).isTrue();
    }

    @Test
    void enInviernoElOffsetDeChileEsMenos4() {
        var ahora = ZonedDateTime.ofInstant(Instant.parse("2026-07-15T14:00:00Z"), CHILE);
        assertThat(ahora.getOffset().getTotalSeconds()).isEqualTo(-4 * 3600);
    }
}
