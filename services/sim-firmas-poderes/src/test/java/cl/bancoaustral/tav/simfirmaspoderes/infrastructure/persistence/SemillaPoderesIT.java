package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.simfirmaspoderes.BasePostgresIT;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;

/** T12 y T13 de la spec HU-12b: la semilla (decisiones 1 y 2) y las restricciones de V2. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SemillaPoderesIT extends BasePostgresIT {

    @Test
    void losTresGruposEstanEnLasCuatroCuentasDeLosRobles() {
        List<Map<String, Object>> filas = jdbc.queryForList("""
                select cuenta, string_agg(nombre || ':' || tipo || ':' || monto_limite, ',' order by monto_limite) g
                from grupo_poder where vigente and rut_empresa = '76123456-0' group by cuenta order by cuenta""");

        assertThat(filas).extracting(f -> f.get("cuenta"))
                .containsExactly("0011223344", "0011223345", "0011223346", "0011223347");
        assertThat(filas).extracting(f -> f.get("g")).containsOnly(
                "Jefatura:INDIVIDUAL:5000000,Gerencia General:INDIVIDUAL:50000000,Directorio:CONJUNTO:500000000");
        assertThat(filas("grupo_poder")).isEqualTo(12);
    }

    @Test
    void pacificoNoTieneGruposYFelipeNoEstaEnNinguno() {
        assertThat(jdbc.queryForObject("select count(*) from grupo_poder where cuenta = '0022334455'", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from grupo_miembro where rut_apoderado = '9876543-3'",
                Integer.class)).isZero();
    }

    @Test
    void losMiembrosTienenLosNombresDelReadme() {
        assertThat(jdbc.queryForList("select distinct rut_apoderado || ' ' || nombre from grupo_miembro order by 1",
                String.class)).containsExactly(
                "13579246-2 Bruno Apoderado", "15975346-8 Carla Apoderada", "16482937-5 Diego Apoderado",
                "18765432-7 Elena Apoderada");
    }

    @Test
    void restriccionesDeTipoLimiteYFk() {
        assertThatThrownBy(() -> jdbc.update("insert into grupo_poder values "
                        + "('99999999-0000-4000-8000-000000000010', '1', '76123456-0', 'X', 'MIXTO', 1, true)"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_grupo_poder_tipo");
        assertThatThrownBy(() -> jdbc.update("insert into grupo_poder values "
                        + "('99999999-0000-4000-8000-000000000011', '1', '76123456-0', 'X', 'INDIVIDUAL', 0, true)"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_grupo_poder_monto_limite");
        assertThatThrownBy(() -> jdbc.update("insert into grupo_miembro values "
                        + "('99999999-0000-4000-8000-000000000012', '13579246-2', 'X')"))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("fk_grupo_miembro_grupo");
    }
}
