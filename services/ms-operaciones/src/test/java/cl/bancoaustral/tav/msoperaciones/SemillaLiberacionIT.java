package cl.bancoaustral.tav.msoperaciones;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;

/**
 * Semilla de demo de la liberación V1001 (spec HU-05, decisión 4; T13): solo con el perfil local o demo, con su propio
 * prefijo de IDs ({@code 0e000000-}) para convivir con V1000. Como {@link SemillaOperacionesIT}, recarga los scripts
 * reales antes de cada test ({@link #recargarSemillas()}).
 */
@ActiveProfiles("local")
class SemillaLiberacionIT extends BaseOperacionesIT {

    /** Feriados de ms-feriados (V2__feriados.sql), los mismos que copia la semilla. */
    private static final Set<LocalDate> FERIADOS = Set.of("2026-01-01", "2026-04-03", "2026-04-04", "2026-05-01",
            "2026-05-21", "2026-06-21", "2026-06-29", "2026-07-16", "2026-08-15", "2026-09-17", "2026-09-18",
            "2026-09-19", "2026-10-12", "2026-10-31", "2026-11-01", "2026-12-08", "2026-12-25", "2026-12-31",
            "2027-01-01", "2027-03-26", "2027-03-27", "2027-05-01", "2027-05-21", "2027-06-21", "2027-06-28",
            "2027-07-16", "2027-08-15", "2027-09-17", "2027-09-18", "2027-09-19", "2027-10-11", "2027-10-31",
            "2027-11-01", "2027-12-08", "2027-12-25", "2027-12-31").stream().map(LocalDate::parse)
            .collect(Collectors.toSet());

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
    void cuatroFirmadasDeLosRoblesUnaPorCuentaDeEscenarioDelCore() {
        List<Map<String, Object>> filas = jdbc.queryForList("""
                select cuenta_cargo, monto, estado, estado_cargo, version, grupo_firma_completa, empresa_id,
                       usuario_registro_id, motivo_rechazo, usuario_liberacion_id
                from operacion where id::text like '0e000000-%' order by cuenta_cargo""");

        assertThat(filas).extracting(f -> f.get("cuenta_cargo"))
                .containsExactly("0011223344", "0011223345", "0011223346", "0011223347");
        assertThat(filas).extracting(f -> ((Number) f.get("monto")).longValue())
                .containsExactly(30_000_000L, 10_000_000L, 20_000_000L, 25_000_000L);
        assertThat(filas).allSatisfy(f -> {
            assertThat(f).containsEntry("estado", "FIRMADA").containsEntry("estado_cargo", "SIN_CARGO")
                    .containsEntry("version", 1).containsEntry("grupo_firma_completa", "Gerencia General")
                    .containsEntry("empresa_id", LOS_ROBLES).containsEntry("usuario_registro_id", ANA);
            assertThat(f.get("motivo_rechazo")).isNull();
            assertThat(f.get("usuario_liberacion_id")).isNull();
        });
    }

    @Test
    void cadaUnaTieneLaFirmaCompletaDeBrunoYSuHistorial() {
        assertThat(jdbc.queryForList("""
                select f.usuario_id, f.rut_firmante, f.resultado, f.grupo_completado from firma f
                where f.operacion_id::text like '0e000000-%'""")).hasSize(4).allSatisfy(f -> assertThat(f)
                .containsEntry("usuario_id", BRUNO).containsEntry("rut_firmante", "13579246-2")
                .containsEntry("resultado", "COMPLETA").containsEntry("grupo_completado", "Gerencia General"));

        List<Map<String, Object>> historial = jdbc.queryForList("""
                select evento, estado_anterior, estado_nuevo, usuario_id, detalle from historial_estado
                where operacion_id::text like '0e000000-%'""");
        assertThat(historial).hasSize(8);
        assertThat(historial).filteredOn(h -> "REGISTRO".equals(h.get("evento"))).hasSize(4)
                .allSatisfy(h -> assertThat(h).containsEntry("estado_nuevo", "REGISTRADA")
                        .containsEntry("usuario_id", ANA));
        assertThat(historial).filteredOn(h -> "FIRMA".equals(h.get("evento"))).hasSize(4)
                .allSatisfy(h -> assertThat(h).containsEntry("estado_anterior", "REGISTRADA")
                        .containsEntry("estado_nuevo", "FIRMADA").containsEntry("usuario_id", BRUNO)
                        .containsEntry("detalle", "Grupo Gerencia General"));
    }

    @Test
    void laFechaDeCurseEsHoyEnChileSiEsHabilOElProximoDiaHabil() {
        LocalDate esperada = jdbc.queryForObject("select (now() at time zone 'America/Santiago')::date",
                LocalDate.class);
        while (!habil(esperada)) {
            esperada = esperada.plusDays(1);
        }

        assertThat(jdbc.queryForList("select distinct fecha_curse from operacion where id::text like '0e000000-%'",
                LocalDate.class)).containsExactly(esperada);
    }

    /**
     * El cálculo de la fecha de la semilla con un "hoy" fijo: se ejecuta el mismo CTE del script V1001 reemplazando
     * solo el "hoy" de la base (T13: fin de semana, feriados encadenados y el 31-12, feriado bancario).
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "2026-12-15, 2026-12-15",   // martes hábil: el mismo día
        "2026-12-19, 2026-12-21",   // sábado → lunes
        "2026-12-25, 2026-12-28",   // Navidad (viernes) → lunes
        "2026-12-31, 2027-01-04",   // 31-12 y 1-1 feriados, luego fin de semana
        "2027-09-17, 2027-09-20"})  // Fiestas Patrias (viernes a domingo) → lunes
    void laFechaDeLaSemillaEsElPrimerDiaHabilDesdeHoy(String hoy, String esperada) throws Exception {
        String script = new String(getClass().getResourceAsStream("/db/seed/V1001__semilla_liberacion.sql")
                .readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        String hoyReal = "(now() AT TIME ZONE 'America/Santiago')::date";
        assertThat(script).contains(hoyReal);
        String cte = script.substring(script.indexOf("WITH feriados"), script.indexOf("SELECT v.id::uuid"))
                .replace(hoyReal, "DATE '" + hoy + "'");

        assertThat(jdbc.queryForObject(cte + " SELECT fecha FROM fecha_curse", LocalDate.class))
                .isEqualTo(LocalDate.parse(esperada));
    }

    @Test
    void conviveConLaSemillaDeLaFirma() {
        assertThat(flyway.info().applied()).extracting(m -> m.getVersion().getVersion()).contains("1000", "1001");
        assertThat(jdbc.queryForObject("select count(*) from operacion where id::text like '0f000000-%'",
                Integer.class)).isEqualTo(4);
    }
}
