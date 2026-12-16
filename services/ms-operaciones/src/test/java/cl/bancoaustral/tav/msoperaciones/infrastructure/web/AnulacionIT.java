package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** POST /operaciones/{id}/anulacion (spec HU-07: E1–E8) contra PostgreSQL real. */
class AnulacionIT extends BaseOperacionesIT {

    static final Instant T0 = Instant.parse("2026-12-13T12:00:00Z");

    @Autowired ObjectMapper json;
    @Autowired DataSource dataSource;

    private ResponseEntity<String> anular(String token, String id, String cuerpo) {
        return enviar(HttpMethod.POST, "/operaciones/" + id + "/anulacion", cuerpo, token);
    }

    private ResponseEntity<String> anular(ContextoUsuario quien, UUID id) {
        return anular(token(quien), id.toString(), null);
    }

    private Map<String, Object> fila(UUID op) {
        return jdbc.queryForMap("select estado, estado_cargo, version, actualizado_en, grupo_firma_completa "
                + "from operacion where id = ?", op);
    }

    private int eventos(UUID op) {
        return jdbc.queryForObject("select count(*) from historial_estado where operacion_id = ?", Integer.class, op);
    }

    private void estado(UUID op, String estado, String cargo, int version) {
        jdbc.update("update operacion set estado = ?, estado_cargo = ?, version = ?, actualizado_en = ? where id = ?",
                estado, cargo, version, Timestamp.from(T0), op);
    }

    private JsonNode detalle(UUID op) throws Exception {
        var r = enviar(HttpMethod.GET, "/operaciones/" + op, null, token(ana()));
        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(r.getBody());
    }

    private void assertProblema(ResponseEntity<String> r, HttpStatus status, String codigo, String detalle)
            throws Exception {
        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(status);
        assertThat(r.getHeaders().getContentType()).hasToString("application/problem+json");
        JsonNode cuerpo = json.readTree(r.getBody());
        assertThat(cuerpo.get("codigo").asText()).isEqualTo(codigo);
        if (detalle != null) {
            assertThat(cuerpo.get("detail").asText()).isEqualTo(detalle);
        }
    }

    // --- E1, E2a, E2b ---

    @Test
    void e1AnulaUnaRegistradaConEventoDeAnaYSaleDeLaBandejaDeFirma() throws Exception {
        UUID op = operacion(LOS_ROBLES, 50_000_000L, "REGISTRADA", HOY.plusDays(3));
        jdbc.update("insert into historial_estado (id, operacion_id, estado_anterior, estado_nuevo, evento, "
                + "usuario_id, ocurrido_en) values (?, ?, null, 'REGISTRADA', 'REGISTRO', ?, ?)", UUID.randomUUID(),
                op, ANA, Timestamp.from(T0));
        estado(op, "REGISTRADA", "SIN_CARGO", 0);
        reloj.fijar(AHORA.plusMinutes(5));

        var r = anular(ana(), op);

        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode cuerpo = json.readTree(r.getBody());
        assertThat(cuerpo.get("id").asText()).isEqualTo(op.toString());
        assertThat(cuerpo.get("estado").asText()).isEqualTo("ANULADA");
        assertThat(cuerpo.get("estadoCargo").asText()).isEqualTo("SIN_CARGO");
        assertThat(fila(op)).containsEntry("estado", "ANULADA").containsEntry("version", 1);

        JsonNode historial = detalle(op).get("historial");
        assertThat(historial).hasSize(2);
        JsonNode anulacion = historial.get(1);
        assertThat(anulacion.get("evento").asText()).isEqualTo("ANULACION");
        assertThat(anulacion.get("estadoAnterior").asText()).isEqualTo("REGISTRADA");
        assertThat(anulacion.get("estadoNuevo").asText()).isEqualTo("ANULADA");
        assertThat(anulacion.get("usuarioId").asText()).isEqualTo(ANA.toString());
        assertThat(anulacion.get("detalle").isNull()).isTrue();

        var bandeja = enviar(HttpMethod.GET, "/operaciones/bandeja-firma", null, token(bruno()));
        assertThat(bandeja.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bandeja.getBody()).doesNotContain(op.toString());
    }

    @Test
    void e2aAnulaUnaFirmaParcialYConservaLaFirmaDeDiego() throws Exception {
        UUID op = operacion(LOS_ROBLES, 120_000_000L, "FIRMA_PARCIAL", HOY);
        estado(op, "FIRMA_PARCIAL", "SIN_CARGO", 1);
        jdbc.update("""
                insert into firma (id, operacion_id, usuario_id, rut_firmante, resultado, grupo_completado, firmado_en)
                values (?, ?, ?, '16482937-5', 'PARCIAL', null, ?)""", UUID.randomUUID(), op, DIEGO,
                Timestamp.from(T0));

        assertThat(anular(ana(), op).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(fila(op)).containsEntry("estado", "ANULADA").containsEntry("version", 2);
        JsonNode firmas = detalle(op).get("firmas");
        assertThat(firmas).singleElement().satisfies(f -> assertThat(f.toString()).contains("16482937-5"));
        assertThat(enviar(HttpMethod.GET, "/operaciones/bandeja-firma", null, token(bruno())).getBody())
                .doesNotContain(op.toString());
    }

    @Test
    void e2bAnulaUnaFirmadaSinCargoConservaElGrupoYSaleDeLaBandejaDeLiberacion() throws Exception {
        UUID op = operacion(LOS_ROBLES, 120_000_000L, "FIRMADA", HOY);
        jdbc.update("update operacion set grupo_firma_completa = 'Directorio', version = 2 where id = ?", op);
        assertThat(bandejaLiberacion(token(ana())).getBody()).contains(op.toString());

        assertThat(anular(ana(), op).getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(fila(op)).containsEntry("estado", "ANULADA").containsEntry("grupo_firma_completa", "Directorio")
                .containsEntry("estado_cargo", "SIN_CARGO");
        assertThat(bandejaLiberacion(token(ana())).getBody()).doesNotContain(op.toString());
    }

    // --- E3, E4, E5 ---

    static Stream<Arguments> noAnulables() {
        String estado = "La operación está %s y no se puede anular";
        return Stream.of(
                Arguments.of("LIBERADA", "APLICADO", 0, estado.formatted("Liberada")),
                Arguments.of("LIBERADA", "PENDIENTE", 1, estado.formatted("Liberada")),
                Arguments.of("RECHAZADA", "RECHAZADO", 0, estado.formatted("Rechazada")),
                Arguments.of("RECHAZADA", "EN_PROCESO", 0, estado.formatted("Rechazada")),
                Arguments.of("ANULADA", "SIN_CARGO", 0, estado.formatted("Anulada")),
                Arguments.of("CADUCADA", "SIN_CARGO", 0, estado.formatted("Caducada")),
                Arguments.of("FIRMADA", "EN_PROCESO", 0, "La operación tiene un cargo en curso"),
                Arguments.of("REGISTRADA", "SIN_CARGO", -1, "La fecha de curse ya pasó"));
    }

    @ParameterizedTest(name = "{0}/{1} (fecha hoy{2}) → 409")
    @MethodSource("noAnulables")
    void e3E4E5NoAnulableEs409SinCambios(String estado, String cargo, int dias, String mensaje) throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, estado, HOY.plusDays(dias));
        estado(op, estado, cargo, 4);
        Map<String, Object> antes = fila(op);

        assertProblema(anular(ana(), op), HttpStatus.CONFLICT, "ESTADO_INVALIDO", mensaje);

        assertThat(fila(op)).isEqualTo(antes);
        assertThat(eventos(op)).isZero();
    }

    @Test
    void laSegundaAnulacionEs409YDejaUnSoloEvento() throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);

        assertThat(anular(ana(), op).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertProblema(anular(ana(), op), HttpStatus.CONFLICT, "ESTADO_INVALIDO",
                "La operación está Anulada y no se puede anular");

        assertThat(eventos(op)).isEqualTo(1);
        assertThat(fila(op)).containsEntry("version", 1);
    }

    // --- E6 ---

    @ParameterizedTest
    @ValueSource(strings = {"16:00", "23:59"})
    void e6SinCorteHorario(String hora) {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);
        reloj.fijar(LocalDateTime.of(HOY, java.time.LocalTime.parse(hora)));

        assertThat(anular(ana(), op).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fila(op)).containsEntry("estado", "ANULADA");
    }

    // --- E7 ---

    @Test
    void e7SinAnularEs403SinCambios() throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);

        assertProblema(anular(carla(), op), HttpStatus.FORBIDDEN, "SIN_FUNCIONALIDAD", null);
        assertProblema(anular(token(carla()), "abc", null), HttpStatus.FORBIDDEN, "SIN_FUNCIONALIDAD", null);

        assertThat(fila(op)).containsEntry("estado", "REGISTRADA");
    }

    @Test
    void e7SinEmpresaActivaEs403YSinTokenEs401() throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);
        var sinEmpresa = new ContextoUsuario(ANA, "12345678-5", null, null, null, Set.of("ANULAR"));

        assertProblema(anular(sinEmpresa, op), HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", null);
        assertProblema(anular(null, op.toString(), null), HttpStatus.UNAUTHORIZED, "TOKEN_INTERNO_INVALIDO", null);

        assertThat(fila(op)).containsEntry("estado", "REGISTRADA");
    }

    // --- E8 ---

    @Test
    void e8OtraEmpresaInexistenteONoUuidEs404() throws Exception {
        UUID dePacifico = operacion(PACIFICO, 30_000_000L, "REGISTRADA", HOY);
        String token = token(ana());

        for (String id : new String[] {dePacifico.toString(), UUID.randomUUID().toString(), "abc",
                dePacifico.toString().toUpperCase().replace("-", ""), "1-1-1-1-1"}) {
            assertProblema(anular(token, id, null), HttpStatus.NOT_FOUND, "OPERACION_NO_ENCONTRADA", null);
        }
        assertThat(fila(dePacifico)).containsEntry("estado", "REGISTRADA");
    }

    // --- Robustez ---

    @Test
    void ignoraElCuerpo() {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);

        var r = anular(token(ana()), op.toString(), "{\"motivo\":\"x\",\"estado\":\"REGISTRADA\"}");

        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(fila(op)).containsEntry("estado", "ANULADA");
    }

    @Test
    void timeoutDeLaBaseDa503() throws Exception {
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", HOY);
        try (Connection bloqueo = dataSource.getConnection()) {
            bloqueo.setAutoCommit(false);
            bloqueo.createStatement().execute("LOCK TABLE operacion IN ACCESS EXCLUSIVE MODE");
            try {
                assertProblema(anular(ana(), op), HttpStatus.SERVICE_UNAVAILABLE, "SERVICIO_NO_DISPONIBLE", null);
            } finally {
                bloqueo.rollback();
            }
        }
        assertThat(fila(op)).containsEntry("estado", "REGISTRADA");
    }

    @Test
    void laFechaVencidaSeEvaluaEnHoraDeChile() {
        // 23:30 del día anterior en Chile: la fecha de ese día sigue vigente
        LocalDate ayer = HOY.minusDays(1);
        UUID op = operacion(LOS_ROBLES, 30_000_000L, "REGISTRADA", ayer);
        reloj.fijar(LocalDateTime.of(ayer, java.time.LocalTime.of(23, 30)));

        assertThat(anular(ana(), op).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
