package cl.bancoaustral.tav.simfirmaspoderes.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** T2 de la spec HU-12b. */
class GrupoPoderTest {

    static final Rut CARLA = new Rut("15975346-8");
    static final Rut DIEGO = new Rut("16482937-5");
    static final Rut BRUNO = new Rut("13579246-2");

    static GrupoPoder grupo(TipoGrupo tipo, long limite, Set<Rut> miembros) {
        return new GrupoPoder(UUID.randomUUID(), "0011223344", "76123456-0", "G", tipo, limite, true, miembros);
    }

    @Test
    void rechazaLimiteCeroONegativo() {
        assertThatThrownBy(() -> grupo(TipoGrupo.INDIVIDUAL, 0, Set.of(BRUNO)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> grupo(TipoGrupo.INDIVIDUAL, -1, Set.of(BRUNO)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rechazaGrupoSinMiembrosOSinNombre() {
        assertThatThrownBy(() -> grupo(TipoGrupo.CONJUNTO, 1, Set.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GrupoPoder(
                        UUID.randomUUID(), "1", "76123456-0", " ", TipoGrupo.INDIVIDUAL, 1, true, Set.of(BRUNO)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cubreHastaElLimiteExacto() {
        var g = grupo(TipoGrupo.INDIVIDUAL, 50_000_000, Set.of(BRUNO));
        assertThat(g.cubre(50_000_000)).isTrue();
        assertThat(g.cubre(50_000_001)).isFalse();
    }

    @Test
    void individualSeCompletaConCualquierMiembro() {
        var g = grupo(TipoGrupo.INDIVIDUAL, 1, Set.of(BRUNO, CARLA));
        assertThat(g.completoCon(List.of(CARLA))).isTrue();
        assertThat(g.completoCon(List.of(DIEGO))).isFalse();
    }

    @Test
    void conjuntoExigeTodosSusMiembros() {
        var g = grupo(TipoGrupo.CONJUNTO, 1, Set.of(CARLA, DIEGO));
        assertThat(g.completoCon(List.of(CARLA))).isFalse();
        assertThat(g.completoCon(List.of(CARLA, DIEGO))).isTrue();
        assertThat(g.completoCon(List.of(CARLA, DIEGO, BRUNO))).isTrue();
        assertThat(g.completoCon(List.of(BRUNO))).isFalse();
    }
}
