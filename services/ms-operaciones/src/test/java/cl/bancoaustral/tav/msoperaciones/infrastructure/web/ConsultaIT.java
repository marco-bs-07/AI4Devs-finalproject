package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** GET /operaciones y GET /operaciones/{id} (spec HU-06: E1–E10, S1–S3) contra PostgreSQL real. */
class ConsultaIT extends BaseOperacionesIT {

    static final Instant T0 = Instant.parse("2026-12-14T12:00:00Z");

    @Autowired ObjectMapper json;
    @Autowired DataSource dataSource;

    private ResponseEntity<String> listar(ContextoUsuario quien, String query) {
        return enviar(HttpMethod.GET, "/operaciones" + (query.isEmpty() ? "" : "?" + query), null, token(quien));
    }

    private JsonNode listarOk(ContextoUsuario quien, String query) throws Exception {
        var r = listar(quien, query);
        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(r.getBody());
    }

    private ResponseEntity<String> detalle(ContextoUsuario quien, String id) {
        return enviar(HttpMethod.GET, "/operaciones/" + id, null, token(quien));
    }

    private JsonNode detalleOk(ContextoUsuario quien, UUID id) throws Exception {
        var r = detalle(quien, id.toString());
        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
        return json.readTree(r.getBody());
    }

    private static List<String> ids(JsonNode pagina) {
        List<String> ids = new ArrayList<>();
        pagina.get("contenido").forEach(o -> ids.add(o.get("id").asText()));
        return ids;
    }

    private void evento(UUID operacion, String anterior, String nuevo, String evento, UUID usuario, String detalle,
            Instant cuando) {
        jdbc.update("""
                insert into historial_estado (id, operacion_id, estado_anterior, estado_nuevo, evento, usuario_id,
                  detalle, ocurrido_en) values (?, ?, ?, ?, ?, ?, ?, ?)""", UUID.randomUUID(), operacion, anterior,
                nuevo, evento, usuario, detalle, Timestamp.from(cuando));
    }

    private void firma(UUID operacion, UUID usuario, String rut, String resultado, String grupo, Instant cuando) {
        jdbc.update("""
                insert into firma (id, operacion_id, usuario_id, rut_firmante, resultado, grupo_completado, firmado_en)
                values (?, ?, ?, ?, ?, ?, ?)""", UUID.randomUUID(), operacion, usuario, rut, resultado, grupo,
                Timestamp.from(cuando));
    }

    private long numero(UUID id) {
        return jdbc.queryForObject("select numero from operacion where id = ?", Long.class, id);
    }

    /** Operación firmada por Diego y después por Carla, completada con Directorio (E5). */
    private UUID firmadaPorDirectorio() {
        UUID id = operacion(LOS_ROBLES, 120_000_000L, "FIRMADA", HOY);
        jdbc.update("update operacion set grupo_firma_completa = 'Directorio', version = 2 where id = ?", id);
        evento(id, null, "REGISTRADA", "REGISTRO", ANA, null, T0);
        firma(id, DIEGO, "16482937-5", "PARCIAL", null, T0.plusSeconds(60));
        evento(id, "REGISTRADA", "FIRMA_PARCIAL", "FIRMA", DIEGO, null, T0.plusSeconds(60));
        evento(id, "FIRMA_PARCIAL", "FIRMA_PARCIAL", "FIRMA_RECHAZADA", ELENA, "MONTO_EXCEDIDO", T0.plusSeconds(90));
        firma(id, CARLA, "15975346-8", "COMPLETA", "Directorio", T0.plusSeconds(120));
        evento(id, "FIRMA_PARCIAL", "FIRMADA", "FIRMA", CARLA, "Grupo Directorio", T0.plusSeconds(120));
        return id;
    }

    // ---------- Listado ----------

    @Test
    void e1ListaSoloLaEmpresaActivaPorNumeroDescendenteConLasCuentasCompletas() throws Exception {
        UUID primera = operacion(LOS_ROBLES, 1L, "FIRMADA", HOY);
        UUID segunda = operacion(LOS_ROBLES, 2L, "REGISTRADA", HOY.plusDays(3));
        UUID tercera = operacion(LOS_ROBLES, 3L, "LIBERADA", HOY.minusDays(5));
        operacion(PACIFICO, 4L, "FIRMADA", HOY);

        JsonNode p = listarOk(ana(), "");

        assertThat(ids(p)).containsExactly(tercera.toString(), segunda.toString(), primera.toString());
        assertThat(p.get("totalElementos").asLong()).isEqualTo(3);
        assertThat(p.get("pagina").asInt()).isZero();
        assertThat(p.get("tamano").asInt()).isEqualTo(20);
        assertThat(p.get("totalPaginas").asInt()).isEqualTo(1);
        JsonNode fila = p.get("contenido").get(2);
        assertThat(fila.get("cuentaCargo").asText()).isEqualTo("0011223344");
        assertThat(fila.get("numero").asLong()).isEqualTo(numero(primera));
        assertThat(fila.get("nombreBeneficiario").asText()).isEqualTo("Servicios Andes SpA");
        assertThat(fila.get("bancoAbonoNombre").asText()).isEqualTo("Banco Cordillera");
        assertThat(fila.get("monto").asLong()).isEqualTo(1L);
        assertThat(fila.get("fechaCurse").asText()).isEqualTo("2026-12-14");
        assertThat(fila.get("estado").asText()).isEqualTo("FIRMADA");
        assertThat(fila.get("estadoCargo").asText()).isEqualTo("SIN_CARGO");
    }

    @Test
    void e1ElenaEnPacificoSoloVePacifico() throws Exception {
        operacion(LOS_ROBLES, 1L, "FIRMADA", HOY);
        UUID suya = operacion(PACIFICO, 2L, "FIRMADA", HOY);

        assertThat(ids(listarOk(elenaEnPacifico(), ""))).containsExactly(suya.toString());
    }

    @Test
    void e2FiltroPorEstadoSinContarLasDeOtraEmpresa() throws Exception {
        UUID firmada = operacion(LOS_ROBLES, 1L, "FIRMADA", HOY);
        operacion(LOS_ROBLES, 2L, "REGISTRADA", HOY);
        operacion(PACIFICO, 3L, "FIRMADA", HOY);

        JsonNode p = listarOk(ana(), "estado=FIRMADA");

        assertThat(ids(p)).containsExactly(firmada.toString());
        assertThat(p.get("totalElementos").asLong()).isEqualTo(1);
    }

    @Test
    void e3FiltroPorFechaDeCurseConLosExtremosIncluidos() throws Exception {
        operacion(LOS_ROBLES, 1L, "REGISTRADA", HOY.minusDays(1));
        UUID desde = operacion(LOS_ROBLES, 2L, "REGISTRADA", HOY);
        UUID hasta = operacion(LOS_ROBLES, 3L, "REGISTRADA", HOY.plusDays(2));
        operacion(LOS_ROBLES, 4L, "REGISTRADA", HOY.plusDays(3));

        assertThat(ids(listarOk(ana(), "desde=2026-12-14&hasta=2026-12-16")))
                .containsExactly(hasta.toString(), desde.toString());
        assertThat(ids(listarOk(ana(), "desde=2026-12-16"))).hasSize(2);
        assertThat(ids(listarOk(ana(), "hasta=2026-12-14"))).hasSize(2);
        assertThat(ids(listarOk(ana(), "desde=2026-12-14&hasta=2026-12-14"))).containsExactly(desde.toString());
    }

    @Test
    void e4RangoInvalidoYParametrosMalFormadosDan400ConTodosLosErrores() throws Exception {
        var r = listar(ana(), "estado=firmada&desde=2026-12-20&hasta=2026-12-10&pagina=-1&tamano=51");

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        JsonNode p = json.readTree(r.getBody());
        assertThat(p.get("codigo").asText()).isEqualTo("SOLICITUD_INVALIDA");
        List<String> errores = new ArrayList<>();
        p.get("errores").forEach(e -> errores.add(e.get("campo").asText() + ":" + e.get("codigo").asText()));
        assertThat(errores).containsExactlyInAnyOrder("estado:VALOR_INVALIDO", "hasta:RANGO_INVALIDO",
                "pagina:VALOR_INVALIDO", "tamano:VALOR_INVALIDO");
        assertThat(listar(ana(), "desde=2026-02-30").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void paginacionConTotalesYPaginaFueraDeRango() throws Exception {
        List<UUID> creadas = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            creadas.add(operacion(LOS_ROBLES, i + 1L, "REGISTRADA", HOY));
        }

        JsonNode primera = listarOk(ana(), "");
        JsonNode segunda = listarOk(ana(), "pagina=1");
        JsonNode fuera = listarOk(ana(), "pagina=5");
        JsonNode chica = listarOk(ana(), "tamano=21");

        assertThat(ids(primera)).hasSize(20).first().isEqualTo(creadas.getLast().toString());
        assertThat(primera.get("totalPaginas").asInt()).isEqualTo(2);
        assertThat(ids(segunda)).containsExactly(creadas.getFirst().toString());
        assertThat(fuera.get("contenido")).isEmpty();
        assertThat(fuera.get("totalElementos").asLong()).isEqualTo(21);
        assertThat(chica.get("totalPaginas").asInt()).isEqualTo(1);
    }

    @Test
    void sinResultadosTotalPaginasEsCero() throws Exception {
        JsonNode p = listarOk(ana(), "estado=CADUCADA");

        assertThat(p.get("contenido")).isEmpty();
        assertThat(p.get("totalElementos").asLong()).isZero();
        assertThat(p.get("totalPaginas").asInt()).isZero();
    }

    @Test
    void e7SinConsultarDa403EnListadoYDetalle() {
        UUID id = operacion(1L);

        var listado = listar(elenaEnLosRobles(), "");
        var unaOperacion = detalle(elenaEnLosRobles(), id.toString());

        assertThat(listado.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(listado.getBody()).contains("SIN_FUNCIONALIDAD");
        assertThat(unaOperacion.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(unaOperacion.getBody()).contains("SIN_FUNCIONALIDAD");
    }

    @Test
    void sinConsultarDa403AunqueLosParametrosSeanInvalidos() {
        assertThat(listar(elenaEnLosRobles(), "tamano=0").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void sinEmpresaActivaDa403AccesoDenegado() {
        var sinEmpresa = new ContextoUsuario(ANA, "12345678-5", null, null, "DELEGADO", Set.of("CONSULTAR"));

        var r = listar(sinEmpresa, "");

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(r.getBody()).contains("ACCESO_DENEGADO");
    }

    @Test
    void sinTokenDa401() {
        var r = enviar(HttpMethod.GET, "/operaciones", null, null);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // ---------- Detalle ----------

    @Test
    void e5DetalleConLasDosFirmasElGrupoYElHistorialCompletoEnOrden() throws Exception {
        UUID id = firmadaPorDirectorio();

        JsonNode d = detalleOk(ana(), id);

        assertThat(d.get("numero").asLong()).isEqualTo(numero(id));
        assertThat(d.get("estado").asText()).isEqualTo("FIRMADA");
        assertThat(d.get("grupoFirmaCompleta").asText()).isEqualTo("Directorio");
        assertThat(d.get("cuentaAbono").asText()).isEqualTo("987654321");
        assertThat(d.get("rutBeneficiario").asText()).isEqualTo("76543210-3");
        assertThat(d.get("usuarioRegistroId").asText()).isEqualTo(ANA.toString());
        assertThat(d.get("usuarioLiberacionId").isNull()).isTrue();
        assertThat(d.get("liberadaEn").isNull()).isTrue();
        JsonNode firmas = d.get("firmas");
        assertThat(firmas).hasSize(2);
        assertThat(firmas.get(0).get("usuarioId").asText()).isEqualTo(DIEGO.toString());
        assertThat(firmas.get(0).get("rutFirmante").asText()).isEqualTo("16482937-5");
        assertThat(firmas.get(0).get("resultado").asText()).isEqualTo("PARCIAL");
        assertThat(firmas.get(0).get("grupoCompletado").isNull()).isTrue();
        assertThat(firmas.get(1).get("usuarioId").asText()).isEqualTo(CARLA.toString());
        assertThat(firmas.get(1).get("grupoCompletado").asText()).isEqualTo("Directorio");
        assertThat(firmas.get(1).get("firmadoEn").asText()).isEqualTo("2026-12-14T09:02:00-03:00");
        List<String> historial = new ArrayList<>();
        d.get("historial").forEach(e -> historial.add(e.get("evento").asText() + ":" + e.get("usuarioId").asText()));
        // D3: la bitácora completa, con la firma rechazada de Elena
        assertThat(historial).containsExactly("REGISTRO:" + ANA, "FIRMA:" + DIEGO, "FIRMA_RECHAZADA:" + ELENA,
                "FIRMA:" + CARLA);
        assertThat(d.get("historial").get(0).get("estadoAnterior").isNull()).isTrue();
        assertThat(d.get("historial").get(2).get("detalle").asText()).isEqualTo("MONTO_EXCEDIDO");
    }

    @Test
    void historialConEventosDelMismoInstanteMuestraElRegistroPrimeroYEsEstable() throws Exception {
        UUID id = operacion(LOS_ROBLES, 1L, "FIRMADA", HOY);
        // Como las semillas: el registro y la firma con el mismo now()
        for (int i = 0; i < 5; i++) {
            evento(id, "REGISTRADA", "FIRMADA", "FIRMA", BRUNO, "Grupo Gerencia General", T0);
        }
        evento(id, null, "REGISTRADA", "REGISTRO", ANA, null, T0);

        JsonNode primera = detalleOk(ana(), id).get("historial");
        JsonNode segunda = detalleOk(ana(), id).get("historial");

        assertThat(primera.get(0).get("evento").asText()).isEqualTo("REGISTRO");
        assertThat(primera).isEqualTo(segunda);
    }

    @Test
    void detalleDeUnaRegistradaSinFirmas() throws Exception {
        UUID id = operacion(1L);

        JsonNode d = detalleOk(ana(), id);

        assertThat(d.get("firmas")).isEmpty();
        assertThat(d.get("historial")).isEmpty();
        assertThat(d.get("grupoFirmaCompleta").isNull()).isTrue();
        assertThat(d.get("motivoRechazo").isNull()).isTrue();
    }

    @Test
    void e6OtraEmpresaInexistenteONoUuidDan404Iguales() throws Exception {
        UUID ajena = operacion(PACIFICO, 1L, "FIRMADA", HOY);

        for (String id : List.of(ajena.toString(), UUID.randomUUID().toString(), "123", "no-es-un-uuid",
                ajena.toString().replace("-", ""))) {
            var r = detalle(ana(), id);
            assertThat(r.getStatusCode()).as(id).isEqualTo(HttpStatus.NOT_FOUND);
            JsonNode p = json.readTree(r.getBody());
            assertThat(p.get("codigo").asText()).isEqualTo("OPERACION_NO_ENCONTRADA");
            assertThat(p.get("detail").asText()).isEqualTo("La operación no existe");
        }
        assertThat(detalleOk(elenaEnPacifico(), ajena).get("id").asText()).isEqualTo(ajena.toString());
    }

    @Test
    void lasBandejasNoLasCapturaElDetalle() {
        assertThat(enviar(HttpMethod.GET, "/operaciones/bandeja-firma", null, token(bruno())).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(enviar(HttpMethod.GET, "/operaciones/bandeja-liberacion", null, token(ana())).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void e8DetalleDeUnaRechazadaPorElCore() throws Exception {
        UUID id = firmada("0011223345", 120_000_000L, HOY);
        Instant intento = T0.plusSeconds(300);
        jdbc.update("""
                update operacion set estado = 'RECHAZADA', estado_cargo = 'RECHAZADO', motivo_rechazo = 'SALDO_INSUFICIENTE',
                  usuario_liberacion_id = ?, liberada_en = ? where id = ?""", ANA, Timestamp.from(intento), id);
        evento(id, null, "REGISTRADA", "REGISTRO", ANA, null, T0);
        evento(id, "FIRMADA", "RECHAZADA", "RECHAZO_CORE", ANA, "SALDO_INSUFICIENTE", intento);

        JsonNode d = detalleOk(ana(), id);

        assertThat(d.get("estado").asText()).isEqualTo("RECHAZADA");
        assertThat(d.get("estadoCargo").asText()).isEqualTo("RECHAZADO");
        assertThat(d.get("motivoRechazo").asText()).isEqualTo("SALDO_INSUFICIENTE");
        assertThat(d.get("usuarioLiberacionId").asText()).isEqualTo(ANA.toString());
        assertThat(d.get("liberadaEn").asText()).isEqualTo("2026-12-14T09:05:00-03:00");
        JsonNode historial = d.get("historial");
        assertThat(historial.get(historial.size() - 1).get("evento").asText()).isEqualTo("RECHAZO_CORE");
    }

    @Test
    void e9DetalleDeUnaLiberadaConCargoPendienteYDeUnCargoIndeterminado() throws Exception {
        UUID pendiente = firmada("0011223344", 1L, HOY.plusDays(2));
        jdbc.update("update operacion set estado = 'LIBERADA', estado_cargo = 'PENDIENTE', usuario_liberacion_id = ?,"
                + " liberada_en = now() where id = ?", CARLA, pendiente);
        UUID indeterminada = firmada("0011223347", 1L, HOY);
        jdbc.update("update operacion set estado = 'RECHAZADA', estado_cargo = 'EN_PROCESO', motivo_rechazo = "
                + "'TIMEOUT_CORE', usuario_liberacion_id = ?, liberada_en = now() where id = ?", ANA, indeterminada);

        JsonNode p = detalleOk(ana(), pendiente);
        JsonNode i = detalleOk(ana(), indeterminada);

        assertThat(p.get("estado").asText()).isEqualTo("LIBERADA");
        assertThat(p.get("estadoCargo").asText()).isEqualTo("PENDIENTE");
        assertThat(p.get("usuarioLiberacionId").asText()).isEqualTo(CARLA.toString());
        assertThat(i.get("estadoCargo").asText()).isEqualTo("EN_PROCESO");
        assertThat(i.get("motivoRechazo").asText()).isEqualTo("TIMEOUT_CORE");
    }

    @Test
    void e9FirmadaConCargoEnProcesoMuestraQuienIntentoLiberarSinEventoDeLiberacion() throws Exception {
        // Cargo inconsistente del core: la operación queda FIRMADA / EN_PROCESO con el intento registrado (HU-05).
        UUID id = firmada("0011223344", 1L, HOY);
        jdbc.update("update operacion set estado_cargo = 'EN_PROCESO', usuario_liberacion_id = ?, liberada_en = now()"
                + " where id = ?", ANA, id);

        JsonNode d = detalleOk(ana(), id);

        assertThat(d.get("estado").asText()).isEqualTo("FIRMADA");
        assertThat(d.get("estadoCargo").asText()).isEqualTo("EN_PROCESO");
        assertThat(d.get("usuarioLiberacionId").asText()).isEqualTo(ANA.toString());
        assertThat(d.get("motivoRechazo").isNull()).isTrue();
        assertThat(d.get("historial").findValuesAsText("evento")).doesNotContain("LIBERACION");
    }

    @Test
    void e10ConsultarNoModificaLaOperacion() throws Exception {
        UUID id = firmadaPorDirectorio();
        Map<String, Object> antes = jdbc.queryForMap("select version, actualizado_en from operacion where id = ?", id);

        listarOk(ana(), "");
        detalleOk(ana(), id);

        assertThat(jdbc.queryForMap("select version, actualizado_en from operacion where id = ?", id))
                .isEqualTo(antes);
        assertThat(jdbc.queryForObject("select count(*) from historial_estado where operacion_id = ?", Integer.class,
                id)).isEqualTo(4);
    }

    @Test
    void timeoutDeLaBaseDa503() throws Exception {
        operacion(1L);
        try (Connection bloqueo = dataSource.getConnection()) {
            bloqueo.setAutoCommit(false);
            bloqueo.createStatement().execute("LOCK TABLE operacion IN ACCESS EXCLUSIVE MODE");
            try {
                var listado = listar(ana(), "");
                var unaOperacion = detalle(ana(), UUID.randomUUID().toString());

                assertThat(listado.getStatusCode()).as(listado.getBody()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                assertThat(listado.getBody()).contains("SERVICIO_NO_DISPONIBLE");
                assertThat(unaOperacion.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            } finally {
                bloqueo.rollback();
            }
        }
    }

    @Test
    void elRegistroIndicaDondeConsultarLaOperacion() throws Exception {
        var r = registrar(feliz(), token(ana()));

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = json.readTree(r.getBody()).get("id").asText();
        assertThat(r.getHeaders().getLocation()).hasToString("/operaciones/" + id);
        assertThat(detalleOk(ana(), UUID.fromString(id)).get("historial").get(0).get("evento").asText())
                .isEqualTo("REGISTRO");
    }
}
