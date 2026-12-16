package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** HU-06: validación del filtro del listado (D1, S1, S2). */
class FiltroConsultaTest {

    @Test
    void sinParametrosEsLaPrimeraPaginaDeVeinteSinFiltros() {
        var f = FiltroConsulta.leer(null, "", "  ", null, null);

        assertThat(f).isEqualTo(FiltroConsulta.sinFiltros());
        assertThat(f.tamano()).isEqualTo(20);
        assertThat(f.desplazamiento()).isZero();
    }

    @Test
    void leeTodosLosParametros() {
        var f = FiltroConsulta.leer("FIRMADA", "2026-12-01", "2026-12-31", "2", "10");

        assertThat(f.estado()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(f.desde()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(f.hasta()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(f.desplazamiento()).isEqualTo(20);
    }

    @Test
    void permiteSoloDesdeOSoloHasta() {
        assertThat(FiltroConsulta.leer(null, "2026-12-01", null, null, null).hasta()).isNull();
        assertThat(FiltroConsulta.leer(null, null, "2026-12-01", null, null).desde()).isNull();
    }

    @Test
    void desdeIgualAHastaEsValido() {
        assertThat(FiltroConsulta.leer(null, "2026-12-15", "2026-12-15", null, null).desde())
                .isEqualTo(LocalDate.of(2026, 12, 15));
    }

    @Test
    void rechazaDesdePosteriorAHasta() {
        assertThatThrownBy(() -> FiltroConsulta.leer(null, "2026-12-16", "2026-12-15", null, null))
                .isInstanceOfSatisfying(SolicitudInvalidaException.class, e -> assertThat(e.errores())
                        .containsExactly(new ErrorDeCampo("hasta", "RANGO_INVALIDO")));
    }

    @Test
    void aceptaUnRangoDe366DiasYRechazaUnoDe367CruzandoUnBisiesto() {
        // 2028 es bisiesto: del 01-01-2028 al 31-12-2028 son 366 días
        assertThat(FiltroConsulta.leer(null, "2028-01-01", "2028-12-31", null, null).desde()).isNotNull();
        assertThatThrownBy(() -> FiltroConsulta.leer(null, "2028-01-01", "2029-01-01", null, null))
                .isInstanceOf(SolicitudInvalidaException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-02-30", "15-12-2026", "2026-12-1", "hoy", "2026-13-01"})
    void rechazaFechasImposiblesOMalFormadas(String fecha) {
        assertThatThrownBy(() -> FiltroConsulta.leer(null, fecha, null, null, null))
                .isInstanceOfSatisfying(SolicitudInvalidaException.class, e -> assertThat(e.errores())
                        .containsExactly(new ErrorDeCampo("desde", "VALOR_INVALIDO")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"firmada", "PENDIENTE", "FIRMADA,LIBERADA"})
    void rechazaEstadosInexistentesOEnMinusculas(String estado) {
        assertThatThrownBy(() -> FiltroConsulta.leer(estado, null, null, null, null))
                .isInstanceOfSatisfying(SolicitudInvalidaException.class, e -> assertThat(e.errores())
                        .containsExactly(new ErrorDeCampo("estado", "VALOR_INVALIDO")));
    }

    @Test
    void tamanoDe1A50() {
        assertThat(FiltroConsulta.leer(null, null, null, null, "1").tamano()).isEqualTo(1);
        assertThat(FiltroConsulta.leer(null, null, null, null, "50").tamano()).isEqualTo(50);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "51", "-1", "abc", "1.5", "99999999999"})
    void rechazaTamanosFueraDeRango(String tamano) {
        assertThatThrownBy(() -> FiltroConsulta.leer(null, null, null, null, tamano))
                .isInstanceOfSatisfying(SolicitudInvalidaException.class, e -> assertThat(e.errores())
                        .containsExactly(new ErrorDeCampo("tamano", "VALOR_INVALIDO")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "abc"})
    void rechazaPaginasInvalidas(String pagina) {
        assertThatThrownBy(() -> FiltroConsulta.leer(null, null, null, pagina, null))
                .isInstanceOfSatisfying(SolicitudInvalidaException.class, e -> assertThat(e.errores())
                        .containsExactly(new ErrorDeCampo("pagina", "VALOR_INVALIDO")));
    }

    @Test
    void informaTodosLosErroresJuntos() {
        assertThatThrownBy(() -> FiltroConsulta.leer("X", "2026-12-20", "2026-12-10", "-3", "0"))
                .isInstanceOfSatisfying(SolicitudInvalidaException.class, e -> assertThat(e.errores())
                        .containsExactlyInAnyOrder(new ErrorDeCampo("estado", "VALOR_INVALIDO"),
                                new ErrorDeCampo("hasta", "RANGO_INVALIDO"),
                                new ErrorDeCampo("pagina", "VALOR_INVALIDO"),
                                new ErrorDeCampo("tamano", "VALOR_INVALIDO")));
    }

    @Test
    void elConstructorTambienValida() {
        assertThatThrownBy(() -> new FiltroConsulta(null, null, null, 0, 0))
                .isInstanceOf(SolicitudInvalidaException.class);
    }
}
