package cl.bancoaustral.tav.msferiados.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msferiados.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;

/** HU-11 (TAV-BE-08) contra PostgreSQL real con la migración V2. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FeriadosControllerIT extends BasePostgresIT {

    /**
     * Oráculo independiente del SQL (T4). Fuente: Código del Trabajo y leyes 19.668 (traslados al lunes),
     * 20.299 (Iglesias Evangélicas), 21.357 (solsticio). 17-09: feriado adicional (decisión de Marco).
     * 31-12: feriado bancario (decisión de Marco, spec HU-11). Pascua 2026-04-05 y 2027-03-28.
     */
    static final List<String> FERIADOS_2026 = List.of("2026-01-01", "2026-04-03", "2026-04-04", "2026-05-01",
            "2026-05-21", "2026-06-21", "2026-06-29", "2026-07-16", "2026-08-15", "2026-09-17", "2026-09-18", "2026-09-19",
            "2026-10-12", "2026-10-31", "2026-11-01", "2026-12-08", "2026-12-25", "2026-12-31");
    static final List<String> FERIADOS_2027 = List.of("2027-01-01", "2027-03-26", "2027-03-27", "2027-05-01",
            "2027-05-21", "2027-06-21",
            "2027-06-28", // San Pedro y San Pablo: el 29 es martes → lunes 28 (ley 19.668)
            "2027-07-16", "2027-08-15", "2027-09-17", "2027-09-18", "2027-09-19",
            "2027-10-11", // Encuentro de Dos Mundos: el 12 es martes → lunes 11 (ley 19.668)
            "2027-10-31", "2027-11-01", "2027-12-08", "2027-12-25", "2027-12-31");

    JsonNode feriados(String desde, String hasta) {
        return get("/feriados?desde=" + desde + "&hasta=" + hasta, tokenDeUsuario(), JsonNode.class).getBody();
    }

    static List<String> fechas(JsonNode lista) {
        List<String> fechas = new ArrayList<>();
        lista.forEach(f -> fechas.add(f.get("fecha").asText()));
        return fechas;
    }

    // --- T4 · migración ---

    @Test
    void laMigracionCargaLosFeriadosDe2026Y2027() {
        assertThat(fechas(feriados("2026-01-01", "2026-12-31"))).containsExactlyElementsOf(FERIADOS_2026);
        assertThat(fechas(feriados("2027-01-01", "2027-12-31"))).containsExactlyElementsOf(FERIADOS_2027);
    }

    // --- T5 · /feriados ---

    @Test
    void septiembreDevuelveExactamenteEl17El18YEl19ConSusDatos() {
        JsonNode r = feriados("2026-09-01", "2026-09-30");

        assertThat(fechas(r)).containsExactly("2026-09-17", "2026-09-18", "2026-09-19");
        assertThat(r.get(0).get("tipo").asText()).isEqualTo("CIVIL");
        assertThat(r.get(0).get("irrenunciable").asBoolean()).isFalse();
        r = feriados("2026-09-18", "2026-09-18");
        assertThat(r.get(0).get("descripcion").asText()).isEqualTo("Independencia Nacional");
        assertThat(r.get(0).get("tipo").asText()).isEqualTo("CIVIL");
        assertThat(r.get(0).get("irrenunciable").asBoolean()).isTrue();
    }

    @Test
    void rangoQueCruzaElAnioIncluyeElFeriadoBancario() {
        JsonNode r = feriados("2026-12-20", "2027-01-04");

        assertThat(fechas(r)).containsExactly("2026-12-25", "2026-12-31", "2027-01-01");
        assertThat(r.get(1).get("tipo").asText()).isEqualTo("BANCARIO");
    }

    @Test
    void bordesInclusivosYRangosSinFeriados() {
        assertThat(fechas(feriados("2026-09-18", "2026-09-18"))).containsExactly("2026-09-18");
        assertThat(fechas(feriados("2026-09-18", "2026-09-19"))).hasSize(2);
        assertThat(feriados("2026-10-13", "2026-10-30")).isEmpty();
    }

    // --- T6 · /dias-habiles ---

    @ParameterizedTest(name = "{0} → habil={1}, motivo={2}")
    @CsvSource({
            "2026-09-18, false, FERIADO",
            "2026-09-17, false, FERIADO",
            "2027-09-17, false, FERIADO",
            "2026-10-17, false, FIN_DE_SEMANA",
            "2026-04-04, false, FERIADO",
            "2026-12-31, false, FERIADO",
            "2027-12-31, false, FERIADO",
            "2026-01-01, false, FERIADO",
    })
    void diasNoHabiles(String fecha, boolean habil, String motivo) {
        JsonNode r = get("/dias-habiles/" + fecha, tokenDeUsuario(), JsonNode.class).getBody();

        assertThat(r.get("fecha").asText()).isEqualTo(fecha);
        assertThat(r.get("habil").asBoolean()).isEqualTo(habil);
        assertThat(r.get("motivo").asText()).isEqualTo(motivo);
    }

    @ParameterizedTest
    @CsvSource({"2026-10-19", "2027-12-30"})
    void diaHabilTraeMotivoNull(String fecha) {
        var r = get("/dias-habiles/" + fecha, tokenDeUsuario(), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody().get("habil").asBoolean()).isTrue();
        assertThat(r.getBody().has("motivo")).isTrue();
        assertThat(r.getBody().get("motivo").isNull()).isTrue();
    }

    // --- T3 integ · fuera del calendario ---

    @ParameterizedTest
    @CsvSource({"/dias-habiles/2025-12-31", "/dias-habiles/2028-01-01",
            "/feriados?desde=2027-12-20&hasta=2028-01-04", "/feriados?desde=2025-12-20&hasta=2026-01-04"})
    void fueraDelCalendarioResponde422(String ruta) {
        var r = get(ruta, tokenDeUsuario(), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(422);
        assertThat(r.getHeaders().getContentType().toString()).contains("application/problem+json");
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("CALENDARIO_NO_DISPONIBLE");
    }

    // --- T7 · errores por campo ---

    @ParameterizedTest(name = "{0} → {1}/{2}")
    @CsvSource({
            "/feriados?hasta=2026-09-30,                       desde, OBLIGATORIO",
            "/feriados?desde=2026-09-01,                       hasta, OBLIGATORIO",
            "/feriados?desde=&hasta=2026-09-30,                desde, OBLIGATORIO",
            "/feriados?desde=2026-02-30&hasta=2026-03-30,      desde, VALOR_INVALIDO",
            "/feriados?desde=2026-9-18&hasta=2026-09-30,       desde, VALOR_INVALIDO",
            "/feriados?desde=18-09-2026&hasta=2026-09-30,      desde, VALOR_INVALIDO",
            "/feriados?desde=2026-09-30&hasta=2026-09-01,      hasta, RANGO_INVALIDO",
            "/feriados?desde=2026-01-01&hasta=2027-01-02,      hasta, RANGO_INVALIDO",
            "/dias-habiles/2026-02-29,                         fecha, VALOR_INVALIDO",
    })
    void erroresDeParametrosConSuCampo(String ruta, String campo, String codigo) {
        var r = get(ruta, tokenDeUsuario(), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(400);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        assertThat(r.getBody().get("errores").get(0).get("campo").asText()).isEqualTo(campo);
        assertThat(r.getBody().get("errores").get(0).get("codigo").asText()).isEqualTo(codigo);
    }

    // --- T12 · seguridad ---

    @Test
    void sinTokenResponde401YConTokenDeServicio403() {
        var sinToken = get("/feriados?desde=2026-09-01&hasta=2026-09-30", null, JsonNode.class);
        var deServicio = get("/dias-habiles/2026-09-18", jwt.firmarDeServicio(), JsonNode.class);

        assertThat(sinToken.getStatusCode().value()).isEqualTo(401);
        assertThat(sinToken.getBody().get("codigo").asText()).isEqualTo("TOKEN_INTERNO_INVALIDO");
        assertThat(deServicio.getStatusCode().value()).isEqualTo(403);
        assertThat(deServicio.getBody().get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void healthNoExigeToken() {
        assertThat(get("/actuator/health", null, String.class).getStatusCode().value()).isEqualTo(200);
    }
}
