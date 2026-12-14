package cl.bancoaustral.tav.msferiados.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msferiados.application.port.out.FeriadoRepositoryPort;
import cl.bancoaustral.tav.msferiados.domain.CalendarioNoDisponibleException;
import cl.bancoaustral.tav.msferiados.domain.Feriado;
import cl.bancoaustral.tav.msferiados.domain.MotivoNoHabil;
import cl.bancoaustral.tav.msferiados.domain.RangoFechas;
import cl.bancoaustral.tav.msferiados.domain.TipoFeriado;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** T3: los casos de uso fallan de forma segura fuera del calendario cargado (2026–2027). */
class ConsultaCalendarioUseCaseTest {

    static final Feriado NAVIDAD = new Feriado(LocalDate.of(2026, 12, 25), "Navidad", TipoFeriado.RELIGIOSO, true);

    final FeriadoRepositoryPort repo = new FeriadoRepositoryPort() {
        public List<Feriado> entre(LocalDate desde, LocalDate hasta) {
            return !NAVIDAD.fecha().isBefore(desde) && !NAVIDAD.fecha().isAfter(hasta) ? List.of(NAVIDAD) : List.of();
        }

        public Set<Integer> aniosCargados() {
            return Set.of(2026, 2027);
        }
    };

    final ConsultarDiaHabilUseCase diaHabil = new ConsultarDiaHabilUseCase(repo);
    final ConsultarFeriadosUseCase feriados = new ConsultarFeriadosUseCase(repo);

    @Test
    void diaHabilUsaLosFeriadosDelRepositorio() {
        assertThat(diaHabil.ejecutar(LocalDate.of(2026, 12, 25)).motivo()).contains(MotivoNoHabil.FERIADO);
        assertThat(diaHabil.ejecutar(LocalDate.of(2026, 12, 24)).habil()).isTrue();
    }

    @Test
    void fechaDeUnAnioSinCalendarioFalla() {
        assertThatThrownBy(() -> diaHabil.ejecutar(LocalDate.of(2025, 12, 31)))
                .isInstanceOf(CalendarioNoDisponibleException.class);
        assertThatThrownBy(() -> diaHabil.ejecutar(LocalDate.of(2028, 1, 1)))
                .isInstanceOf(CalendarioNoDisponibleException.class);
    }

    @Test
    void rangoQueTocaUnAnioSinCalendarioFallaCompleto() {
        assertThatThrownBy(() -> feriados.ejecutar(new RangoFechas(LocalDate.of(2025, 12, 20), LocalDate.of(2026, 1, 5))))
                .isInstanceOf(CalendarioNoDisponibleException.class);
        assertThatThrownBy(() -> feriados.ejecutar(new RangoFechas(LocalDate.of(2027, 12, 20), LocalDate.of(2028, 1, 4))))
                .isInstanceOf(CalendarioNoDisponibleException.class);
    }

    @Test
    void rangoDentroDelCalendarioDevuelveSusFeriados() {
        assertThat(feriados.ejecutar(new RangoFechas(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))))
                .containsExactly(NAVIDAD);
    }
}
