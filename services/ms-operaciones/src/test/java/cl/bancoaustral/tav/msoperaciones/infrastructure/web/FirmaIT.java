package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
 * POST /operaciones/firmas de punta a punta en el servicio: PostgreSQL real y sim-firmas-poderes con WireMock según
 * el contrato de readme §2.2 (spec HU-04: T6, T7, T11, T22, T23, T24).
 */
class FirmaIT extends BaseOperacionesIT {

    private static final String BRUNO_RUT = "13579246-2";
    private static final String CARLA_RUT = "15975346-8";
    private static final String DIEGO_RUT = "16482937-5";

    @Autowired ObjectMapper json;

    private JsonNode cuerpo(ResponseEntity<String> respuesta) throws Exception {
        return json.readTree(respuesta.getBody());
    }

    private Map<String, Object> filaOperacion(UUID id) {
        return jdbc.queryForMap("select estado, version, grupo_firma_completa from operacion where id = ?", id);
    }

    private List<Map<String, Object>> historial(UUID id, String evento) {
        return jdbc.queryForList("select estado_anterior, estado_nuevo, usuario_id, detalle from historial_estado "
                + "where operacion_id = ? and evento = ? order by ocurrido_en", id, evento);
    }

    private int firmas(UUID id) {
        return jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, id);
    }

    @Test
    void e1BrunoCompletaConGerenciaGeneralYQuedaTodoPersistido() throws Exception {
        UUID op = operacion(10_000_000);
        poderes(BRUNO_RUT, "[]", "FIRMA_COMPLETA", "Gerencia General");

        var respuesta = firmarLote(token(bruno()), op);

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode r = cuerpo(respuesta);
        assertThat(r.at("/resumen/total").asInt()).isEqualTo(1);
        assertThat(r.at("/resumen/exitosas").asInt()).isEqualTo(1);
        assertThat(r.at("/resumen/rechazadas").asInt()).isZero();
        JsonNode res = r.at("/resultados/0");
        assertThat(res.get("operacionId").asText()).isEqualTo(op.toString());
        assertThat(res.get("numero").asLong()).isGreaterThanOrEqualTo(1000L);
        assertThat(res.get("resultado").asText()).isEqualTo("FIRMA_COMPLETA");
        assertThat(res.get("estado").asText()).isEqualTo("FIRMADA");
        assertThat(res.get("grupo").asText()).isEqualTo("Gerencia General");
        assertThat(res.get("codigoError").isNull()).isTrue();

        assertThat(filaOperacion(op)).containsEntry("estado", "FIRMADA").containsEntry("version", 1)
                .containsEntry("grupo_firma_completa", "Gerencia General");
        var firma = jdbc.queryForMap("select usuario_id, rut_firmante, resultado, grupo_completado from firma "
                + "where operacion_id = ?", op);
        assertThat(firma).containsEntry("usuario_id", BRUNO).containsEntry("rut_firmante", BRUNO_RUT)
                .containsEntry("resultado", "COMPLETA").containsEntry("grupo_completado", "Gerencia General");
        assertThat(historial(op, "FIRMA")).singleElement().satisfies(h -> assertThat(h)
                .containsEntry("estado_anterior", "REGISTRADA").containsEntry("estado_nuevo", "FIRMADA")
                .containsEntry("usuario_id", BRUNO).containsEntry("detalle", "Grupo Gerencia General"));
    }

    @Test
    void e2FirmaConjuntaCarlaParcialYDiegoCompletaEnviandoLaFirmaPrevia() throws Exception {
        UUID op = operacion(120_000_000);
        poderes(CARLA_RUT, "[]", "FIRMA_PARCIAL", "Directorio");
        poderes(DIEGO_RUT, "[\"" + CARLA_RUT + "\"]", "FIRMA_COMPLETA", "Directorio");

        JsonNode carla = cuerpo(firmarLote(token(carla()), op)).at("/resultados/0");
        assertThat(carla.get("resultado").asText()).isEqualTo("FIRMA_PARCIAL");
        assertThat(carla.get("estado").asText()).isEqualTo("FIRMA_PARCIAL");
        assertThat(carla.get("grupo").asText()).isEqualTo("Directorio");
        assertThat(filaOperacion(op)).containsEntry("estado", "FIRMA_PARCIAL").containsEntry("version", 1);
        assertThat(filaOperacion(op).get("grupo_firma_completa")).isNull();

        JsonNode diego = cuerpo(firmarLote(token(diego()), op)).at("/resultados/0");
        assertThat(diego.get("resultado").asText()).isEqualTo("FIRMA_COMPLETA");
        assertThat(diego.get("estado").asText()).isEqualTo("FIRMADA");
        assertThat(diego.get("grupo").asText()).isEqualTo("Directorio");
        assertThat(filaOperacion(op)).containsEntry("estado", "FIRMADA").containsEntry("version", 2)
                .containsEntry("grupo_firma_completa", "Directorio");
        assertThat(firmas(op)).isEqualTo(2);
        assertThat(historial(op, "FIRMA")).hasSize(2);
        assertThat(historial(op, "FIRMA_RECHAZADA")).isEmpty();
    }

    @Test
    void e3ElenaExcedeSuLimiteYLaOperacionNoCambia() throws Exception {
        UUID op = operacion(10_000_000);
        poderes("18765432-7", "[]", "MONTO_EXCEDIDO", null);

        JsonNode r = cuerpo(firmarLote(token(elenaEnLosRobles()), op));

        assertThat(r.at("/resumen/rechazadas").asInt()).isEqualTo(1);
        JsonNode res = r.at("/resultados/0");
        assertThat(res.get("resultado").asText()).isEqualTo("RECHAZADA");
        assertThat(res.get("estado").asText()).isEqualTo("REGISTRADA");
        assertThat(res.get("codigoError").asText()).isEqualTo("MONTO_EXCEDIDO");
        assertThat(res.get("mensaje").asText()).isEqualTo("El monto excede el límite de sus poderes");
        assertThat(res.get("grupo").isNull()).isTrue();
        // RN-13: una firma rechazada no altera la operación (ni su versión)
        assertThat(filaOperacion(op)).containsEntry("estado", "REGISTRADA").containsEntry("version", 0);
        assertThat(firmas(op)).isZero();
        assertThat(historial(op, "FIRMA_RECHAZADA")).singleElement().satisfies(h -> assertThat(h)
                .containsEntry("estado_anterior", "REGISTRADA").containsEntry("estado_nuevo", "REGISTRADA")
                .containsEntry("usuario_id", ELENA).containsEntry("detalle", "MONTO_EXCEDIDO"));
    }

    @Test
    void felipeSinPoderesSobreLaCuenta() throws Exception {
        UUID op = operacion(10_000_000);
        poderes("9876543-3", "[]", "SIN_PODERES", null);

        JsonNode res = cuerpo(firmarLote(token(felipe()), op)).at("/resultados/0");

        assertThat(res.get("codigoError").asText()).isEqualTo("SIN_PODERES");
        assertThat(res.get("mensaje").asText()).isEqualTo("No tiene poderes sobre la cuenta cargo");
        assertThat(historial(op, "FIRMA_RECHAZADA")).singleElement()
                .satisfies(h -> assertThat(h).containsEntry("detalle", "SIN_PODERES"));
    }

    @Test
    void e6LoteMixtoEnElOrdenDelRequestConBrunoCompletandoLaParcialDeDiego() throws Exception {
        UUID chica = operacion(10_000_000);
        UUID parcial = operacion(40_000_000);
        UUID grande = operacion(800_000_000);
        // La de $40M ya tiene la firma de Diego (como en la semilla): Bruno la completa con Gerencia General (RN-12)
        poderes(DIEGO_RUT, "[]", "FIRMA_PARCIAL", "Directorio");
        firmarLote(token(diego()), parcial);
        poderes(BRUNO_RUT, "[]", "FIRMA_COMPLETA", "Gerencia General");
        poderes(BRUNO_RUT, "[\"" + DIEGO_RUT + "\"]", "FIRMA_COMPLETA", "Gerencia General");
        SERVICIOS.stubFor(post(urlEqualTo("/poderes/evaluar-firma")).atPriority(1)
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath("$.monto",
                        com.github.tomakehurst.wiremock.client.WireMock.equalTo("800000000")))
                .willReturn(com.github.tomakehurst.wiremock.client.WireMock.okJson(
                        "{\"resultado\":\"MONTO_EXCEDIDO\",\"grupo\":null}")));

        JsonNode r = cuerpo(firmarLote(token(bruno()), grande, chica, parcial));

        assertThat(r.at("/resumen/total").asInt()).isEqualTo(3);
        assertThat(r.at("/resumen/exitosas").asInt()).isEqualTo(2);
        assertThat(r.at("/resumen/rechazadas").asInt()).isEqualTo(1);
        assertThat(r.at("/resultados/0/operacionId").asText()).isEqualTo(grande.toString());
        assertThat(r.at("/resultados/0/codigoError").asText()).isEqualTo("MONTO_EXCEDIDO");
        assertThat(r.at("/resultados/1/operacionId").asText()).isEqualTo(chica.toString());
        assertThat(r.at("/resultados/1/resultado").asText()).isEqualTo("FIRMA_COMPLETA");
        assertThat(r.at("/resultados/2/operacionId").asText()).isEqualTo(parcial.toString());
        assertThat(r.at("/resultados/2/resultado").asText()).isEqualTo("FIRMA_COMPLETA");
        assertThat(filaOperacion(parcial)).containsEntry("estado", "FIRMADA")
                .containsEntry("grupo_firma_completa", "Gerencia General");
        assertThat(filaOperacion(grande)).containsEntry("estado", "REGISTRADA");
    }

    @Test
    void e6CarlaFirmaElLoteMixtoDelGherkin() throws Exception {
        UUID parcial = operacion(40_000_000);
        UUID sinFirmas = operacion(120_000_000);
        UUID grande = operacion(800_000_000);
        poderes(DIEGO_RUT, "[]", "FIRMA_PARCIAL", "Directorio");
        firmarLote(token(diego()), parcial);
        poderes(CARLA_RUT, "[\"" + DIEGO_RUT + "\"]", "FIRMA_COMPLETA", "Directorio");
        poderes(CARLA_RUT, "[]", "FIRMA_PARCIAL", "Directorio");
        SERVICIOS.stubFor(post(urlEqualTo("/poderes/evaluar-firma")).atPriority(1)
                .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath("$.monto",
                        com.github.tomakehurst.wiremock.client.WireMock.equalTo("800000000")))
                .willReturn(com.github.tomakehurst.wiremock.client.WireMock.okJson(
                        "{\"resultado\":\"MONTO_EXCEDIDO\",\"grupo\":null}")));

        JsonNode r = cuerpo(firmarLote(token(carla()), parcial, sinFirmas, grande));

        assertThat(r.at("/resultados/0/resultado").asText()).isEqualTo("FIRMA_COMPLETA");
        assertThat(r.at("/resultados/1/resultado").asText()).isEqualTo("FIRMA_PARCIAL");
        assertThat(r.at("/resultados/2/resultado").asText()).isEqualTo("RECHAZADA");
        assertThat(r.at("/resultados/2/codigoError").asText()).isEqualTo("MONTO_EXCEDIDO");
        // Solo cambian de estado las dos primeras
        assertThat(filaOperacion(parcial)).containsEntry("estado", "FIRMADA")
                .containsEntry("grupo_firma_completa", "Directorio");
        assertThat(filaOperacion(sinFirmas)).containsEntry("estado", "FIRMA_PARCIAL");
        assertThat(filaOperacion(grande)).containsEntry("estado", "REGISTRADA").containsEntry("version", 0);
    }

    @Test
    void firmaDuplicadaSeRechazaSinLlamarAlSimulador() throws Exception {
        UUID op = operacion(120_000_000);
        poderes(CARLA_RUT, "[]", "FIRMA_PARCIAL", "Directorio");
        firmarLote(token(carla()), op);

        JsonNode res = cuerpo(firmarLote(token(carla()), op)).at("/resultados/0");

        assertThat(res.get("codigoError").asText()).isEqualTo("FIRMA_DUPLICADA");
        assertThat(res.get("mensaje").asText()).isEqualTo("Ya firmó esta operación");
        assertThat(res.get("estado").asText()).isEqualTo("FIRMA_PARCIAL");
        assertThat(llamadasAPoderes()).isEqualTo(1);
        assertThat(firmas(op)).isEqualTo(1);
        assertThat(filaOperacion(op)).containsEntry("version", 1);
    }

    @Test
    void otraEmpresaYUnIdInexistenteRespondenLoMismo() throws Exception {
        UUID dePacifico = operacion(PACIFICO, 10_000_000, "REGISTRADA", LocalDate.of(2026, 12, 15));
        UUID inexistente = UUID.randomUUID();

        JsonNode r = cuerpo(firmarLote(token(bruno()), dePacifico, inexistente));

        for (int i = 0; i < 2; i++) {
            JsonNode res = r.at("/resultados/" + i);
            assertThat(res.get("codigoError").asText()).isEqualTo("OPERACION_NO_ENCONTRADA");
            assertThat(res.get("mensaje").asText()).isEqualTo("Operación no encontrada");
            assertThat(res.get("numero").isNull()).isTrue();
            assertThat(res.get("estado").isNull()).isTrue();
        }
        assertThat(llamadasAPoderes()).isZero();
        // Sin evento: no se revela ni se toca una operación de otra empresa
        assertThat(historial(dePacifico, "FIRMA_RECHAZADA")).isEmpty();
    }

    @Test
    void lotesInvalidosResponden400LoteInvalido() throws Exception {
        String bruno = token(bruno());
        var once = new ArrayList<String>();
        for (int i = 0; i < 11; i++) {
            once.add("\"" + UUID.randomUUID() + "\"");
        }
        UUID repetido = UUID.randomUUID();
        List<String> cuerpos = List.of("{\"operacionIds\":[]}", "{\"operacionIds\":[" + String.join(",", once) + "]}",
                "{\"operacionIds\":[\"" + repetido + "\",\"" + repetido + "\"]}", "{\"operacionIds\":[\"no-uuid\"]}",
                "{\"operacionIds\":[1]}", "{\"operacionIds\":null}", "{}", "[]", "{mal json");
        for (String c : cuerpos) {
            var respuesta = enviar(HttpMethod.POST, "/operaciones/firmas", c, bruno);
            assertThat(respuesta.getStatusCode()).as(c).isEqualTo(HttpStatus.BAD_REQUEST);
            JsonNode problema = cuerpo(respuesta);
            assertThat(problema.get("codigo").asText()).as(c).isEqualTo("LOTE_INVALIDO");
            assertThat(problema.at("/errores/0/campo").asText()).as(c).isEqualTo("operacionIds");
        }
        assertThat(llamadasAPoderes()).isZero();
    }

    @Test
    void sinFirmarONoApoderadoResponde403EnFirmaYBandeja() throws Exception {
        UUID op = operacion(10_000_000);
        var apoderadoSinFirmar = new ContextoUsuario(BRUNO, BRUNO_RUT, LOS_ROBLES, "76123456-0", "APODERADO",
                Set.of("CONSULTAR"));
        var delegadoConFirmar = new ContextoUsuario(ANA, "12345678-5", LOS_ROBLES, "76123456-0", "DELEGADO",
                Set.of("FIRMAR"));
        for (ContextoUsuario c : List.of(ana(), elenaEnPacifico(), apoderadoSinFirmar, delegadoConFirmar)) {
            var firma = enviar(HttpMethod.POST, "/operaciones/firmas", "{mal json", token(c));
            assertThat(firma.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(cuerpo(firma).get("codigo").asText()).isEqualTo("SIN_FUNCIONALIDAD");
            var bandeja = enviar(HttpMethod.GET, "/operaciones/bandeja-firma", null, token(c));
            assertThat(bandeja.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(cuerpo(bandeja).get("codigo").asText()).isEqualTo("SIN_FUNCIONALIDAD");
        }
        var sinEmpresa = new ContextoUsuario(BRUNO, BRUNO_RUT, null, null, "APODERADO", Set.of("FIRMAR"));
        var respuestaSinEmpresa = firmarLote(token(sinEmpresa), op);
        assertThat(respuestaSinEmpresa.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(cuerpo(respuestaSinEmpresa).get("detail").asText()).contains("empresa activa");
        var rutInvalido = new ContextoUsuario(BRUNO, "13579246-0", LOS_ROBLES, "76123456-0", "APODERADO",
                Set.of("FIRMAR"));
        var respuestaRutInvalido = firmarLote(token(rutInvalido), op);
        assertThat(respuestaRutInvalido.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(cuerpo(respuestaRutInvalido).get("codigo").asText()).isEqualTo("ACCESO_DENEGADO");
        assertThat(cuerpo(respuestaRutInvalido).get("detail").asText()).contains("RUT");
        assertThat(firmarLote(null, op).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(llamadasAPoderes()).isZero();
        assertThat(filaOperacion(op)).containsEntry("estado", "REGISTRADA");
    }

    @Test
    void simuladorCaidoRechazaConServicioNoDisponibleYNoInsisteEnElLote() throws Exception {
        UUID a = operacion(10_000_000);
        UUID b = operacion(20_000_000);
        SERVICIOS.stubFor(post(urlEqualTo("/poderes/evaluar-firma")).willReturn(aResponse().withStatus(500)));

        var respuesta = firmarLote(token(bruno()), a, b);

        assertThat(respuesta.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode r = cuerpo(respuesta);
        assertThat(r.at("/resumen/rechazadas").asInt()).isEqualTo(2);
        assertThat(r.at("/resultados/0/codigoError").asText()).isEqualTo("SERVICIO_NO_DISPONIBLE");
        assertThat(r.at("/resultados/0/mensaje").asText()).isEqualTo("No se pudo evaluar la firma; intente nuevamente");
        assertThat(r.at("/resultados/1/codigoError").asText()).isEqualTo("SERVICIO_NO_DISPONIBLE");
        assertThat(llamadasAPoderes()).isEqualTo(1);
        assertThat(historial(a, "FIRMA_RECHAZADA")).singleElement()
                .satisfies(h -> assertThat(h).containsEntry("detalle", "SERVICIO_NO_DISPONIBLE"));
        assertThat(historial(b, "FIRMA_RECHAZADA")).hasSize(1);
    }

    @Test
    void desdeLas16NoSeFirmaLaDeHoyYLaVencidaEsEstadoInvalido() throws Exception {
        reloj.fijar(LocalDateTime.of(2026, 12, 15, 16, 0, 0));
        UUID hoy = operacion(LOS_ROBLES, 10_000_000, "REGISTRADA", LocalDate.of(2026, 12, 15));
        UUID vencida = operacion(LOS_ROBLES, 10_000_000, "REGISTRADA", LocalDate.of(2026, 12, 14));
        UUID manana = operacion(LOS_ROBLES, 10_000_000, "REGISTRADA", LocalDate.of(2026, 12, 16));
        poderes(BRUNO_RUT, "[]", "FIRMA_COMPLETA", "Gerencia General");

        JsonNode r = cuerpo(firmarLote(token(bruno()), hoy, vencida, manana));

        assertThat(r.at("/resultados/0/codigoError").asText()).isEqualTo("CORTE_HORARIO");
        assertThat(r.at("/resultados/0/mensaje").asText())
                .isEqualTo("Después de las 16:00 no se firman operaciones con fecha de curse de hoy");
        assertThat(r.at("/resultados/1/codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
        assertThat(r.at("/resultados/1/mensaje").asText()).isEqualTo("La fecha de curse ya pasó");
        assertThat(r.at("/resultados/2/resultado").asText()).isEqualTo("FIRMA_COMPLETA");
        assertThat(llamadasAPoderes()).isEqualTo(1);
        assertThat(historial(hoy, "FIRMA_RECHAZADA")).singleElement()
                .satisfies(h -> assertThat(h).containsEntry("detalle", "CORTE_HORARIO"));
    }

    @Test
    void unaOperacionYaFirmadaEsEstadoInvalido() throws Exception {
        UUID op = operacion(LOS_ROBLES, 10_000_000, "FIRMADA", LocalDate.of(2026, 12, 15));

        JsonNode res = cuerpo(firmarLote(token(bruno()), op)).at("/resultados/0");

        assertThat(res.get("codigoError").asText()).isEqualTo("ESTADO_INVALIDO");
        assertThat(res.get("mensaje").asText()).isEqualTo("La operación ya no admite firmas");
        assertThat(res.get("estado").asText()).isEqualTo("FIRMADA");
        assertThat(llamadasAPoderes()).isZero();
    }

    @Test
    void loteDeDiezSeFirmaCompletoYRapido() throws Exception {
        UUID[] ids = new UUID[10];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = operacion(1_000_000 + i);
        }
        poderes(BRUNO_RUT, "[]", "FIRMA_COMPLETA", "Gerencia General");

        long inicio = System.nanoTime();
        JsonNode r = cuerpo(firmarLote(token(bruno()), ids));
        long ms = (System.nanoTime() - inicio) / 1_000_000;

        assertThat(r.at("/resumen/total").asInt()).isEqualTo(10);
        assertThat(r.at("/resumen/exitosas").asInt()).isEqualTo(10);
        assertThat(ms).isLessThan(2_000);
        assertThat(jdbc.queryForObject("select count(*) from operacion where estado = 'FIRMADA'", Integer.class))
                .isEqualTo(10);
    }
}
