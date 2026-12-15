package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * POST /operaciones/liberaciones de punta a punta en el servicio: PostgreSQL real y sim-core-cuentas con WireMock
 * según el contrato de readme §2.2 (spec HU-05: T8, T9, T14; L1–L5, L8–L12). Reloj de negocio: lunes 14-12-2026,
 * 10:15:30 de Chile.
 */
class LiberacionIT extends BaseOperacionesIT {

    private static final LocalDate MANANA = HOY.plusDays(1);

    @Autowired ObjectMapper json;

    private JsonNode cuerpo(ResponseEntity<String> respuesta) throws Exception {
        return json.readTree(respuesta.getBody());
    }

    private JsonNode resultado(ResponseEntity<String> respuesta, int i) throws Exception {
        assertThat(respuesta.getStatusCode()).as(respuesta.getBody()).isEqualTo(HttpStatus.OK);
        return cuerpo(respuesta).at("/resultados/" + i);
    }

    private Map<String, Object> fila(UUID id) {
        return jdbc.queryForMap("select estado, estado_cargo, motivo_rechazo, usuario_liberacion_id, liberada_en, "
                + "actualizado_en, version from operacion where id = ?", id);
    }

    private List<Map<String, Object>> historial(UUID id) {
        return jdbc.queryForList("select estado_anterior, estado_nuevo, evento, usuario_id, detalle, ocurrido_en "
                + "from historial_estado where operacion_id = ? order by ocurrido_en", id);
    }

    private Timestamp ahora() {
        return Timestamp.from(clock.instant());
    }

    // ---------- E1–E8 del Gherkin y escenarios propuestos ----------

    @Test
    void e1HoyDentroDelHorarioQuedaLiberadaConElCargoAplicado() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        cargo("0011223344", "OK");

        var respuesta = liberarLote(token(ana()), op);

        JsonNode r = resultado(respuesta, 0);
        assertThat(r.get("operacionId").asText()).isEqualTo(op.toString());
        assertThat(r.get("numero").asLong()).isGreaterThanOrEqualTo(1000L);
        assertThat(r.get("resultado").asText()).isEqualTo("LIBERADA");
        assertThat(r.get("estado").asText()).isEqualTo("LIBERADA");
        assertThat(r.get("estadoCargo").asText()).isEqualTo("APLICADO");
        assertThat(r.get("fechaCurse").asText()).isEqualTo(HOY.toString());
        assertThat(r.get("codigoError").isNull()).isTrue();
        assertThat(cuerpo(respuesta).at("/resumen/exitosas").asInt()).isEqualTo(1);
        assertThat(fila(op)).containsEntry("estado", "LIBERADA").containsEntry("estado_cargo", "APLICADO")
                .containsEntry("usuario_liberacion_id", ANA).containsEntry("liberada_en", ahora())
                .containsEntry("version", 3);
        assertThat(fila(op).get("motivo_rechazo")).isNull();
        assertThat(historial(op)).singleElement().satisfies(h -> assertThat(h)
                .containsEntry("estado_anterior", "FIRMADA").containsEntry("estado_nuevo", "LIBERADA")
                .containsEntry("evento", "LIBERACION").containsEntry("usuario_id", ANA)
                .containsEntry("detalle", "CARGO_APLICADO"));
        assertThat(llamadasACargos()).isEqualTo(1);
        assertThat(llamadasAReversa()).isZero();
    }

    @Test
    void e2DesdeLas16ConFechaDeHoyEsCorteHorarioYSigueFirmada() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        reloj.fijar(LocalDateTime.of(2026, 12, 14, 16, 0));

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("resultado").asText()).isEqualTo("RECHAZADA");
        assertThat(r.get("codigoError").asText()).isEqualTo("CORTE_HORARIO");
        assertThat(r.get("mensaje").asText())
                .isEqualTo("Después de las 16:00 no se liberan operaciones con fecha de curse de hoy");
        assertThat(r.get("estado").asText()).isEqualTo("FIRMADA");
        assertThat(r.get("estadoCargo").asText()).isEqualTo("SIN_CARGO");
        assertThat(fila(op)).containsEntry("estado", "FIRMADA").containsEntry("version", 1);
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void e3FechaFuturaACualquierHoraQuedaLiberadaConElCargoPendienteSinLlamarAlCoreL4() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, MANANA);
        reloj.fijar(LocalDateTime.of(2026, 12, 14, 22, 0));

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("resultado").asText()).isEqualTo("LIBERADA");
        assertThat(r.get("estadoCargo").asText()).isEqualTo("PENDIENTE");
        assertThat(r.get("fechaCurse").asText()).isEqualTo(MANANA.toString());
        assertThat(fila(op)).containsEntry("estado", "LIBERADA").containsEntry("estado_cargo", "PENDIENTE")
                .containsEntry("usuario_liberacion_id", ANA).containsEntry("liberada_en", ahora())
                .containsEntry("version", 2);
        assertThat(historial(op)).singleElement().satisfies(h -> assertThat(h)
                .containsEntry("evento", "LIBERACION").containsEntry("detalle", "CARGO_PENDIENTE"));
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void e4SaldoInsuficienteQuedaRechazada() throws Exception {
        UUID op = firmada("0011223345", 10_000_000L, HOY);
        cargo("0011223345", "SALDO_INSUFICIENTE");

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("resultado").asText()).isEqualTo("RECHAZADA");
        assertThat(r.get("estado").asText()).isEqualTo("RECHAZADA");
        assertThat(r.get("estadoCargo").asText()).isEqualTo("RECHAZADO");
        assertThat(r.get("codigoError").asText()).isEqualTo("SALDO_INSUFICIENTE");
        assertThat(r.get("mensaje").asText()).isEqualTo("Saldo insuficiente en la cuenta cargo");
        assertThat(fila(op)).containsEntry("estado", "RECHAZADA").containsEntry("estado_cargo", "RECHAZADO")
                .containsEntry("motivo_rechazo", "SALDO_INSUFICIENTE").containsEntry("usuario_liberacion_id", ANA)
                .containsEntry("liberada_en", ahora()).containsEntry("version", 3);
        assertThat(historial(op)).singleElement().satisfies(h -> assertThat(h)
                .containsEntry("estado_anterior", "FIRMADA").containsEntry("estado_nuevo", "RECHAZADA")
                .containsEntry("evento", "RECHAZO_CORE").containsEntry("detalle", "SALDO_INSUFICIENTE"));
        assertThat(llamadasAReversa()).isZero();
    }

    @Test
    void e5CuentaBloqueadaQuedaRechazada() throws Exception {
        UUID op = firmada("0011223346", 20_000_000L, HOY);
        cargo("0011223346", "CUENTA_BLOQUEADA");

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("codigoError").asText()).isEqualTo("CUENTA_BLOQUEADA");
        assertThat(fila(op)).containsEntry("estado", "RECHAZADA").containsEntry("estado_cargo", "RECHAZADO")
                .containsEntry("motivo_rechazo", "CUENTA_BLOQUEADA");
        assertThat(historial(op)).extracting(h -> h.get("detalle")).containsExactly("CUENTA_BLOQUEADA");
    }

    @Test
    void e6TimeoutDelCoreInstruyeLaReversaSinReintentarYQuedaReversado() throws Exception {
        UUID op = firmada("0011223347", 25_000_000L, HOY);
        // El simulador real no aplica el cargo de 3347: su reversa responde NO_APLICA
        cargo("0011223347", okJson("{\"resultado\":\"OK\"}").withFixedDelay(1_500));
        reversa(okJson("{\"idOperacion\":\"x\",\"resultado\":\"NO_APLICA\"}"));

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("resultado").asText()).isEqualTo("RECHAZADA");
        assertThat(r.get("estadoCargo").asText()).isEqualTo("REVERSADO");
        assertThat(r.get("codigoError").asText()).isEqualTo("TIMEOUT_CORE");
        assertThat(r.get("mensaje").asText()).isEqualTo("El core no confirmó el cargo; se instruyó su reversa");
        assertThat(fila(op)).containsEntry("estado", "RECHAZADA").containsEntry("estado_cargo", "REVERSADO")
                .containsEntry("motivo_rechazo", "TIMEOUT_CORE");
        assertThat(historial(op)).extracting(h -> h.get("evento") + "/" + h.get("detalle"))
                .containsExactly("RECHAZO_CORE/TIMEOUT_CORE");
        assertThat(llamadasACargos()).isEqualTo(1);
        assertThat(llamadasAReversa()).isEqualTo(1);
    }

    @Test
    void e6ConLaReversaConfirmadaTambienQuedaReversado() throws Exception {
        UUID op = firmada("0011223347", 25_000_000L, HOY);
        cargo("0011223347", aResponse().withStatus(504).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":504,\"codigo\":\"TIEMPO_EXCEDIDO\"}"));
        reversa(okJson("{\"resultado\":\"REVERSADA\",\"saldoResultante\":1}"));

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("estadoCargo").asText()).isEqualTo("REVERSADO");
        assertThat(fila(op)).containsEntry("estado_cargo", "REVERSADO").containsEntry("motivo_rechazo",
                "TIMEOUT_CORE");
    }

    @Test
    void l2SiLaReversaFallaQuedaRechazadaConElCargoEnProceso() throws Exception {
        UUID op = firmada("0011223347", 25_000_000L, HOY);
        cargo("0011223347", aResponse().withStatus(500));
        reversa(aResponse().withStatus(500));

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("resultado").asText()).isEqualTo("RECHAZADA");
        assertThat(r.get("codigoError").asText()).isEqualTo("TIMEOUT_CORE");
        assertThat(r.get("estadoCargo").asText()).isEqualTo("EN_PROCESO");
        assertThat(r.get("mensaje").asText()).isEqualTo("Resultado del cargo en verificación, no reintente");
        assertThat(fila(op)).containsEntry("estado", "RECHAZADA").containsEntry("estado_cargo", "EN_PROCESO")
                .containsEntry("motivo_rechazo", "TIMEOUT_CORE");
        assertThat(llamadasACargos()).isEqualTo(1);
    }

    @Test
    void e7LoteMixtoDevuelveElResultadoDeCadaUnaEnOrden() throws Exception {
        UUID ok = firmada("0011223344", 30_000_000L, HOY);
        UUID sinSaldo = firmada("0011223345", 10_000_000L, HOY);
        cargo("0011223344", "OK");
        cargo("0011223345", "SALDO_INSUFICIENTE");

        var respuesta = liberarLote(token(ana()), ok, sinSaldo);

        JsonNode c = cuerpo(respuesta);
        assertThat(c.at("/resumen/total").asInt()).isEqualTo(2);
        assertThat(c.at("/resumen/exitosas").asInt()).isEqualTo(1);
        assertThat(c.at("/resumen/rechazadas").asInt()).isEqualTo(1);
        assertThat(c.at("/resultados/0/operacionId").asText()).isEqualTo(ok.toString());
        assertThat(c.at("/resultados/0/resultado").asText()).isEqualTo("LIBERADA");
        assertThat(c.at("/resultados/1/operacionId").asText()).isEqualTo(sinSaldo.toString());
        assertThat(c.at("/resultados/1/codigoError").asText()).isEqualTo("SALDO_INSUFICIENTE");
    }

    @Test
    void e8UnaFirmaParcialEnElLoteEsEstadoInvalidoSinAfectarAlResto() throws Exception {
        UUID parcial = operacion(LOS_ROBLES, 40_000_000L, "FIRMA_PARCIAL", HOY);
        UUID ok = firmada("0011223344", 30_000_000L, HOY);
        cargo("0011223344", "OK");

        var respuesta = liberarLote(token(ana()), parcial, ok);

        JsonNode r0 = resultado(respuesta, 0);
        assertThat(r0.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
        assertThat(r0.get("estado").asText()).isEqualTo("FIRMA_PARCIAL");
        assertThat(resultado(respuesta, 1).get("resultado").asText()).isEqualTo("LIBERADA");
        assertThat(fila(parcial)).containsEntry("estado", "FIRMA_PARCIAL").containsEntry("version", 0);
        assertThat(llamadasACargos()).isEqualTo(1);
    }

    @Test
    void unaFechaDeCurseVencidaEsEstadoInvalido() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY.minusDays(3));

        JsonNode r = resultado(liberarLote(token(ana()), op), 0);

        assertThat(r.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
        assertThat(r.get("mensaje").asText()).isEqualTo("La fecha de curse ya pasó");
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void l3UnRechazoLocalNoCambiaVersionNiFechaNiHistorialYNoLlamaAlCore() throws Exception {
        UUID liberada = firmada("0011223344", 30_000_000L, HOY);
        jdbc.update("update operacion set estado = 'LIBERADA', estado_cargo = 'APLICADO' where id = ?", liberada);
        var antes = fila(liberada);

        JsonNode r = resultado(liberarLote(token(ana()), liberada), 0);

        assertThat(r.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
        assertThat(fila(liberada)).isEqualTo(antes);
        assertThat(historial(liberada)).isEmpty();
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void l5Los404Y409DelCoreNoReversan() throws Exception {
        UUID noEncontrada = firmada("0011223344", 30_000_000L, HOY);
        UUID inconsistente = firmada("0011223345", 10_000_000L, HOY);
        cargo("0011223344", aResponse().withStatus(404).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":404,\"codigo\":\"CUENTA_NO_ENCONTRADA\"}"));
        cargo("0011223345", aResponse().withStatus(409).withHeader("Content-Type", "application/problem+json")
                .withBody("{\"status\":409,\"codigo\":\"CARGO_INCONSISTENTE\"}"));

        var respuesta = liberarLote(token(ana()), noEncontrada, inconsistente);

        assertThat(resultado(respuesta, 0).get("codigoError").asText()).isEqualTo("SERVICIO_NO_DISPONIBLE");
        assertThat(resultado(respuesta, 1).get("codigoError").asText()).isEqualTo("SERVICIO_NO_DISPONIBLE");
        assertThat(resultado(respuesta, 0).get("mensaje").asText())
                .isEqualTo("No se pudo procesar la liberación; intente nuevamente");
        assertThat(resultado(respuesta, 1).get("mensaje").asText())
                .isEqualTo("Resultado del cargo en verificación, no reintente");
        // 404: vuelve a SIN_CARGO y puede reintentarse; 409 inconsistente: queda EN_PROCESO para la conciliación (S3)
        assertThat(fila(noEncontrada)).containsEntry("estado", "FIRMADA").containsEntry("estado_cargo", "SIN_CARGO");
        assertThat(fila(inconsistente)).containsEntry("estado", "FIRMADA")
                .containsEntry("estado_cargo", "EN_PROCESO");
        assertThat(historial(noEncontrada)).isEmpty();
        assertThat(historial(inconsistente)).isEmpty();
        assertThat(llamadasAReversa()).isZero();
    }

    // ---------- Autorización, empresa y lote ----------

    @Test
    void carlaApoderadaConLiberarTambienPuedeLiberar() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, MANANA);

        JsonNode r = resultado(liberarLote(token(carla()), op), 0);

        assertThat(r.get("resultado").asText()).isEqualTo("LIBERADA");
        assertThat(fila(op)).containsEntry("usuario_liberacion_id", CARLA);
    }

    @Test
    void l11SinLiberarEs403SinEscriturasNiLlamadasAlCore() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);
        var antes = fila(op);

        for (ContextoUsuario c : List.of(bruno(), elenaEnPacifico())) {
            var respuesta = enviar(HttpMethod.POST, "/operaciones/liberaciones", "{mal json", token(c));
            assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(cuerpo(respuesta).get("codigo").asText()).isEqualTo("SIN_FUNCIONALIDAD");
            var lote = liberarLote(token(c), op);
            assertThat(lote.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(fila(op)).isEqualTo(antes);
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void l9L10TokenDeServicioEs403YSinTokenEs401() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, HOY);

        var servicio = liberarLote(jwt.firmarDeServicio(), op);
        assertThat(servicio.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(cuerpo(servicio).get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
        var sinToken = liberarLote(null, op);
        assertThat(sinToken.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(cuerpo(sinToken).get("codigo").asText()).isEqualTo("TOKEN_INTERNO_INVALIDO");
        assertThat(fila(op)).containsEntry("estado", "FIRMADA").containsEntry("version", 1);
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void sinEmpresaActivaEs403() throws Exception {
        var sinEmpresa = new ContextoUsuario(ANA, "12345678-5", null, null, null, Set.of("LIBERAR"));

        var respuesta = liberarLote(token(sinEmpresa), UUID.randomUUID());

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(cuerpo(respuesta).get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
    }

    @Test
    void t14LotesInvalidosSon400SinLlamarAlCore() throws Exception {
        UUID id = UUID.randomUUID();
        var once = new StringBuilder();
        for (int i = 0; i < 11; i++) {
            once.append(i == 0 ? "" : ",").append('"').append(UUID.randomUUID()).append('"');
        }
        List<String> cuerpos = List.of("{\"operacionIds\":[]}", "{\"operacionIds\":[" + once + "]}",
                "{\"operacionIds\":[\"" + id + "\",\"" + id + "\"]}",
                // L8: el mismo UUID en mayúsculas y minúsculas es repetido
                "{\"operacionIds\":[\"" + id + "\",\"" + id.toString().toUpperCase() + "\"]}",
                "{\"operacionIds\":[\"no-es-uuid\"]}", "{\"operacionIds\":[null]}", "{}", "{mal json", "");
        for (String c : cuerpos) {
            var respuesta = enviar(HttpMethod.POST, "/operaciones/liberaciones", c, token(ana()));
            assertThat(respuesta.getStatusCode()).as(c).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(cuerpo(respuesta).get("codigo").asText()).as(c).isEqualTo("LOTE_INVALIDO");
        }
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void unaOperacionDeOtraEmpresaOInexistenteNoSeEncuentra() throws Exception {
        UUID dePacifico = operacion(PACIFICO, 30_000_000L, "FIRMADA", HOY);

        var respuesta = liberarLote(token(ana()), dePacifico, UUID.randomUUID());

        for (int i = 0; i < 2; i++) {
            JsonNode r = resultado(respuesta, i);
            assertThat(r.get("codigoError").asText()).isEqualTo("OPERACION_NO_ENCONTRADA");
            assertThat(r.get("numero").isNull()).isTrue();
            assertThat(r.get("estado").isNull()).isTrue();
        }
        assertThat(fila(dePacifico)).containsEntry("estado", "FIRMADA");
        assertThat(llamadasACargos()).isZero();
    }

    @Test
    void l12LosCamposExtraDelCuerpoSeIgnoranYManaElUsuarioDelToken() throws Exception {
        UUID op = firmada("0011223344", 30_000_000L, MANANA);

        var respuesta = enviar(HttpMethod.POST, "/operaciones/liberaciones", """
                {"operacionIds":["%s"],"usuarioId":"%s","empresaId":"%s","codigoTotp":"123456"}"""
                .formatted(op, DIEGO, PACIFICO), token(ana()));

        assertThat(resultado(respuesta, 0).get("resultado").asText()).isEqualTo("LIBERADA");
        assertThat(fila(op)).containsEntry("usuario_liberacion_id", ANA);
    }
}
