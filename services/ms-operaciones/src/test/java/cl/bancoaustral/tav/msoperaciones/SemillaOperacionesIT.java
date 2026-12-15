package cl.bancoaustral.tav.msoperaciones;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;

/**
 * Semilla de demo (spec HU-04, decisión 3; T12 y T25): solo con el perfil local o demo. Antes de cada test recarga
 * los scripts reales de db/seed ({@link #recargarSemillas()}); que Flyway los aplique lo prueba el último test.
 */
@ActiveProfiles("local")
class SemillaOperacionesIT extends BaseOperacionesIT {

    /** Feriados de ms-feriados (V2__feriados.sql), los mismos que copia la semilla. */
    private static final Set<LocalDate> FERIADOS = Set.of("2026-01-01", "2026-04-03", "2026-04-04", "2026-05-01",
            "2026-05-21", "2026-06-21", "2026-06-29", "2026-07-16", "2026-08-15", "2026-09-17", "2026-09-18",
            "2026-09-19", "2026-10-12", "2026-10-31", "2026-11-01", "2026-12-08", "2026-12-25", "2026-12-31",
            "2027-01-01", "2027-03-26", "2027-03-27", "2027-05-01", "2027-05-21", "2027-06-21", "2027-06-28",
            "2027-07-16", "2027-08-15", "2027-09-17", "2027-09-18", "2027-09-19", "2027-10-11", "2027-10-31",
            "2027-11-01", "2027-12-08", "2027-12-25", "2027-12-31").stream().map(LocalDate::parse)
            .collect(java.util.stream.Collectors.toSet());

    private static final UUID DE_40M = UUID.fromString("0f000000-0000-4000-8000-000000000002");

    @Autowired Flyway flyway;

    /** Redefinida con su propia anotación: en JUnit 5 un @BeforeEach redefinido sin anotar no se ejecuta. */
    @Override
    @org.junit.jupiter.api.BeforeEach
    protected void reiniciar() {
        reloj.fijar(AHORA);
        recargarSemillas();
    }

    private static boolean habil(LocalDate d) {
        return d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && !FERIADOS.contains(d);
    }

    @Test
    void cuatroOperacionesDeLosRoblesConLosMontosYEstadosDelGherkin() {
        List<Map<String, Object>> filas = jdbc.queryForList("""
                select monto, estado, estado_cargo, version, cuenta_cargo, empresa_id, usuario_registro_id
                from operacion where id::text like '0f000000-%' order by monto""");

        assertThat(filas).extracting(f -> ((Number) f.get("monto")).longValue())
                .containsExactly(10_000_000L, 40_000_000L, 120_000_000L, 800_000_000L);
        assertThat(filas).extracting(f -> f.get("estado"))
                .containsExactly("REGISTRADA", "FIRMA_PARCIAL", "REGISTRADA", "REGISTRADA");
        assertThat(filas).extracting(f -> f.get("version")).containsExactly(0, 1, 0, 0);
        assertThat(filas).allSatisfy(f -> assertThat(f).containsEntry("estado_cargo", "SIN_CARGO")
                .containsEntry("cuenta_cargo", "0011223344").containsEntry("empresa_id", LOS_ROBLES)
                .containsEntry("usuario_registro_id", ANA));
    }

    @Test
    void laDe40MTieneLaFirmaParcialDeDiegoYSuHistorial() {
        assertThat(jdbc.queryForList("select usuario_id, rut_firmante, resultado, grupo_completado from firma "
                + "where operacion_id = ?", DE_40M)).singleElement().satisfies(f -> {
                    assertThat(f).containsEntry("usuario_id", DIEGO).containsEntry("rut_firmante", "16482937-5")
                            .containsEntry("resultado", "PARCIAL");
                    assertThat(f.get("grupo_completado")).isNull();
                });
        assertThat(jdbc.queryForList("select evento, usuario_id, estado_nuevo from historial_estado "
                + "where operacion_id = ? order by evento desc", DE_40M))
                .extracting(h -> h.get("evento") + "/" + h.get("estado_nuevo"))
                .containsExactly("REGISTRO/REGISTRADA", "FIRMA/FIRMA_PARCIAL");
        assertThat(jdbc.queryForObject("select count(*) from historial_estado where operacion_id::text like "
                + "'0f000000-%' and evento = 'REGISTRO' and usuario_id = ?", Integer.class, ANA)).isEqualTo(4);
    }

    @Test
    void laFechaDeCurseEsElPrimerDiaHabilPosteriorAHoyEnChile() {
        // "Hoy" según la base, que es la que calculó la semilla al arrancar
        LocalDate hoy = jdbc.queryForObject("select (now() at time zone 'America/Santiago')::date", LocalDate.class);
        LocalDate esperada = hoy.plusDays(1);
        while (!habil(esperada)) {
            esperada = esperada.plusDays(1);
        }

        assertThat(jdbc.queryForList("select distinct fecha_curse from operacion where id::text like '0f000000-%'",
                LocalDate.class)).containsExactly(esperada);
    }

    @Test
    void conElPerfilLocalFlywayAplicaLaSemilla() {
        assertThat(flyway.info().applied()).extracting(m -> m.getVersion().getVersion()).contains("1000");
    }
}
