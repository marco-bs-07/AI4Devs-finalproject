package cl.bancoaustral.tav.msoperaciones.infrastructure.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

/**
 * HU-08 contra PostgreSQL: el job de caducidad llamado a través del proxy de Spring (ShedLock incluido), con el
 * reloj de negocio a las 23:30 de Chile del 14-12-2026.
 */
@ExtendWith(OutputCaptureExtension.class)
class CaducidadIT extends BaseOperacionesIT {

    static final LocalDate AYER = HOY.minusDays(1);
    static final LocalDate MANANA = HOY.plusDays(1);

    @Autowired CaducidadJob job;
    @Autowired DataSource dataSource;
    @Autowired ObjectMapper json;

    @BeforeEach
    void alas2330() {
        liberarBloqueo();
        reloj.fijar(HOY.atTime(23, 30));
    }

    /**
     * Vence el bloqueo de la corrida anterior (lockAtLeastFor = 1 min). No se borra la fila: ShedLock recuerda que
     * ya la insertó y desde entonces solo intenta un UPDATE, que sin fila no tomaría el bloqueo.
     */
    void liberarBloqueo() {
        jdbc.update("update shedlock set lock_until = timezone('utc', now()) - interval '1 second'");
    }

    /** Operación de Los Robles con el estado, el cargo y la fecha dados, en la versión 3. */
    UUID op(String estado, String cargo, LocalDate fecha) {
        UUID id = operacion(LOS_ROBLES, 30_000_000L, estado, fecha);
        jdbc.update("update operacion set estado_cargo = ?, version = 3, actualizado_en = '2026-12-14 09:00:00-03' "
                + "where id = ?", cargo, id);
        if ("LIBERADA".equals(estado) || ("FIRMADA".equals(estado) && !"SIN_CARGO".equals(cargo))) {
            jdbc.update("update operacion set usuario_liberacion_id = ?, liberada_en = '2026-12-12 11:00:00-03', "
                    + "grupo_firma_completa = 'Gerencia General' where id = ?", CARLA, id);
        }
        return id;
    }

    Map<String, Object> fila(UUID id) {
        return jdbc.queryForMap("select estado, estado_cargo, version, actualizado_en, usuario_liberacion_id, "
                + "liberada_en, grupo_firma_completa from operacion where id = ?", id);
    }

    List<Map<String, Object>> eventosCaducidad(UUID id) {
        return jdbc.queryForList("select estado_anterior, estado_nuevo, usuario_id, detalle, ocurrido_en "
                + "from historial_estado where operacion_id = ? and evento = 'CADUCIDAD'", id);
    }

    int eventos() {
        return jdbc.queryForObject("select count(*) from historial_estado", Integer.class);
    }

    @Test
    void e1CaducanLasDelDiaNoLiberadasConUnEventoSinUsuarioNiDetalle() {
        UUID registrada = op("REGISTRADA", "SIN_CARGO", HOY);
        UUID parcial = op("FIRMA_PARCIAL", "SIN_CARGO", HOY);
        UUID firmada = op("FIRMADA", "SIN_CARGO", HOY);
        jdbc.update("insert into firma (id, operacion_id, usuario_id, rut_firmante, resultado, firmado_en) "
                + "values (?, ?, ?, '16482937-5', 'PARCIAL', now())", UUID.randomUUID(), parcial, DIEGO);

        job.ejecutar();

        for (UUID id : List.of(registrada, parcial, firmada)) {
            Map<String, Object> f = fila(id);
            assertThat(f).containsEntry("estado", "CADUCADA").containsEntry("estado_cargo", "SIN_CARGO")
                    .containsEntry("version", 4);
            assertThat(((java.sql.Timestamp) f.get("actualizado_en")).toInstant()).isEqualTo(clock.instant());
            List<Map<String, Object>> ev = eventosCaducidad(id);
            assertThat(ev).singleElement().satisfies(e -> {
                assertThat(e).containsEntry("estado_nuevo", "CADUCADA");
                assertThat(e.get("usuario_id")).isNull();
                assertThat(e.get("detalle")).isNull();
                assertThat(((java.sql.Timestamp) e.get("ocurrido_en")).toInstant()).isEqualTo(clock.instant());
            });
        }
        assertThat(eventosCaducidad(parcial).get(0)).containsEntry("estado_anterior", "FIRMA_PARCIAL");
        assertThat(jdbc.queryForObject("select count(*) from firma where operacion_id = ?", Integer.class, parcial))
                .isEqualTo(1);
    }

    @Test
    void e2UnaLiberadaConElCargoPendienteCaducaSinCargoYConservaLaLiberacion() {
        UUID liberada = op("LIBERADA", "PENDIENTE", HOY);

        job.ejecutar();

        assertThat(fila(liberada)).containsEntry("estado", "CADUCADA").containsEntry("estado_cargo", "SIN_CARGO")
                .containsEntry("usuario_liberacion_id", CARLA).containsEntry("grupo_firma_completa", "Gerencia General");
        assertThat(((java.sql.Timestamp) fila(liberada).get("liberada_en")).toInstant())
                .isEqualTo(java.time.Instant.parse("2026-12-12T14:00:00Z"));
        assertThat(eventosCaducidad(liberada)).singleElement()
                .satisfies(e -> assertThat(e).containsEntry("estado_anterior", "LIBERADA")
                        .containsEntry("detalle", "CARGO_NO_EJECUTADO"));
    }

    @Test
    void e3NoCambianLasQueNoCaducan() {
        List<UUID> intactas = List.of(op("LIBERADA", "APLICADO", HOY), op("RECHAZADA", "RECHAZADO", HOY),
                op("ANULADA", "SIN_CARGO", HOY), op("CADUCADA", "SIN_CARGO", HOY), op("FIRMADA", "EN_PROCESO", HOY),
                op("REGISTRADA", "SIN_CARGO", MANANA), op("LIBERADA", "PENDIENTE", MANANA));
        List<Map<String, Object>> antes = intactas.stream().map(this::fila).toList();

        job.ejecutar();

        assertThat(intactas.stream().map(this::fila).toList()).isEqualTo(antes);
        assertThat(eventos()).isZero();
    }

    @Test
    void e4LasRezagadasTambienCaducan() {
        UUID registrada = op("REGISTRADA", "SIN_CARGO", AYER);
        UUID liberada = op("LIBERADA", "PENDIENTE", AYER.minusDays(3));
        UUID enProceso = op("FIRMADA", "EN_PROCESO", AYER);

        job.ejecutar();

        assertThat(fila(registrada)).containsEntry("estado", "CADUCADA");
        assertThat(fila(liberada)).containsEntry("estado", "CADUCADA").containsEntry("estado_cargo", "SIN_CARGO");
        assertThat(eventosCaducidad(liberada).get(0)).containsEntry("detalle", "CARGO_NO_EJECUTADO");
        assertThat(fila(enProceso)).containsEntry("estado", "FIRMADA").containsEntry("estado_cargo", "EN_PROCESO");
    }

    @Test
    void e5LasDosCorridasDeLas2330RepetidasEnAbrilCaducanUnaSolaVez(CapturedOutput salida) {
        // 2027-04-04 a las 00:00 los relojes vuelven a las 23:00 del 3: las 23:30 del 3 ocurren a las 02:30Z (-03)
        // y a las 03:30Z (-04). Las dos corridas tienen el mismo "hoy" (el 3) y la segunda no hace nada.
        LocalDate tres = LocalDate.of(2027, 4, 3);
        UUID registrada = op("REGISTRADA", "SIN_CARGO", tres);
        UUID liberada = op("LIBERADA", "PENDIENTE", tres);
        UUID delCuatro = op("REGISTRADA", "SIN_CARGO", tres.plusDays(1));
        reloj.fijar(java.time.Instant.parse("2027-04-04T02:30:00Z"));
        job.ejecutar();
        assertThat(eventos()).isEqualTo(2);

        liberarBloqueo(); // una hora después el bloqueo de la primera ya venció
        reloj.fijar(java.time.Instant.parse("2027-04-04T03:30:00Z"));
        job.ejecutar();

        assertThat(eventos()).isEqualTo(2);
        assertThat(fila(registrada)).containsEntry("estado", "CADUCADA").containsEntry("version", 4);
        assertThat(fila(liberada)).containsEntry("estado", "CADUCADA");
        assertThat(fila(delCuatro)).containsEntry("estado", "REGISTRADA");
        assertThat(salida.getOut()).contains("Caducidad terminada: 0 caducadas, 0 omitidas por concurrencia, "
                + "0 fallidas");
    }

    @Test
    void e6ConElBloqueoTomadoPorOtraInstanciaNoHaceNada() {
        UUID registrada = op("REGISTRADA", "SIN_CARGO", HOY);
        jdbc.update("insert into shedlock (name, lock_until, locked_at, locked_by) values ('caducidad', "
                + "timezone('utc', now()) + interval '5 minutes', timezone('utc', now()), 'otra-instancia') "
                + "on conflict (name) do update set lock_until = excluded.lock_until, locked_by = excluded.locked_by");

        job.ejecutar();

        assertThat(fila(registrada)).containsEntry("estado", "REGISTRADA");
        assertThat(eventos()).isZero();
    }

    @Test
    void e6SinBloqueoCorreYDejaLaFilaDeShedLock() {
        UUID registrada = op("REGISTRADA", "SIN_CARGO", HOY);

        job.ejecutar();

        assertThat(fila(registrada)).containsEntry("estado", "CADUCADA");
        Map<String, Object> bloqueo = jdbc.queryForMap("select locked_by, lock_until > timezone('utc', now()) "
                + "as vigente from shedlock where name = 'caducidad'");
        assertThat(bloqueo.get("locked_by")).isNotEqualTo("otra-instancia");
        assertThat(bloqueo).containsEntry("vigente", true); // lockAtLeastFor = 1 min
        // Una segunda llamada en el mismo minuto no corre (lockAtLeastFor)
        UUID otra = op("REGISTRADA", "SIN_CARGO", HOY);
        job.ejecutar();
        assertThat(fila(otra)).containsEntry("estado", "REGISTRADA");
    }

    @Test
    void updateDefensivoMismaVersionPeroEstadoNoCaducableNoActualizaNiInsertaEvento() {
        UUID id = op("REGISTRADA", "SIN_CARGO", HOY);
        var adaptador = new cl.bancoaustral.tav.msoperaciones.infrastructure.persistence.CaducidadRepositoryAdapter(
                jdbc, java.time.Duration.ofSeconds(1), java.time.Duration.ofSeconds(10));
        var leida = adaptador.buscar(id).orElseThrow();
        var caducidad = leida.caducar(clock.instant());
        // Otra acción la anuló sin subir la versión (caso de defensa en profundidad)
        jdbc.update("update operacion set estado = 'ANULADA' where id = ?", id);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> adaptador.guardar(caducidad, leida.version()))
                .isInstanceOf(cl.bancoaustral.tav.msoperaciones.application.port.out.CaducidadRepositoryPort
                        .ConflictoDeVersionException.class);
        assertThat(fila(id)).containsEntry("estado", "ANULADA").containsEntry("version", 3);
        assertThat(eventos()).isZero();
    }

    @Test
    void e8SiFallaElEventoSeRevierteElUpdateYLasDemasCaducan(CapturedOutput salida) {
        UUID falla = op("REGISTRADA", "SIN_CARGO", HOY);
        UUID otra = op("FIRMADA", "SIN_CARGO", HOY);
        jdbc.execute("""
                create function falla_caducidad() returns trigger language plpgsql as $$
                begin
                  if new.evento = 'CADUCIDAD' and new.operacion_id = '%s' then
                    raise exception 'falla forzada del evento';
                  end if;
                  return new;
                end $$""".formatted(falla));
        jdbc.execute("create trigger falla_caducidad before insert on historial_estado for each row "
                + "execute function falla_caducidad()");
        try {
            job.ejecutar();
        } finally {
            jdbc.execute("drop trigger falla_caducidad on historial_estado");
            jdbc.execute("drop function falla_caducidad()");
        }

        assertThat(fila(falla)).containsEntry("estado", "REGISTRADA").containsEntry("version", 3);
        assertThat(eventosCaducidad(falla)).isEmpty();
        assertThat(fila(otra)).containsEntry("estado", "CADUCADA");
        assertThat(salida.getOut()).contains("Caducidad terminada: 1 caducadas, 0 omitidas por concurrencia, "
                + "1 fallidas");
    }

    @Test
    void e8UnTimeoutDeLaBaseEnUnaOperacionNoDetieneALasDemas(CapturedOutput salida) throws Exception {
        UUID a = op("REGISTRADA", "SIN_CARGO", HOY);
        UUID bloqueada = op("FIRMA_PARCIAL", "SIN_CARGO", HOY);
        UUID c = op("FIRMADA", "SIN_CARGO", AYER);
        try (Connection otra = dataSource.getConnection()) {
            otra.setAutoCommit(false);
            try (var st = otra.prepareStatement("select id from operacion where id = ? for update")) {
                st.setObject(1, bloqueada);
                st.executeQuery();
            }
            job.ejecutar(); // el UPDATE de la bloqueada espera más que el statement_timeout de 1 s
            otra.rollback();
        }

        assertThat(fila(a)).containsEntry("estado", "CADUCADA");
        assertThat(fila(c)).containsEntry("estado", "CADUCADA");
        assertThat(fila(bloqueada)).containsEntry("estado", "FIRMA_PARCIAL").containsEntry("version", 3);
        assertThat(salida.getOut()).contains("Caducidad terminada: 2 caducadas, 0 omitidas por concurrencia, "
                + "1 fallidas");
    }

    @Test
    void e8SiFallaLaLecturaDeCandidatasElJobRegistraElErrorYNoLanza(CapturedOutput salida) {
        op("REGISTRADA", "SIN_CARGO", HOY);
        jdbc.execute("alter table operacion rename to operacion_oculta");
        try {
            job.ejecutar();
        } finally {
            jdbc.execute("alter table operacion_oculta rename to operacion");
        }
        assertThat(salida.getOut()).contains("La caducidad no pudo ejecutarse");
        assertThat(eventos()).isZero();
    }

    @Test
    void elLogDelResumenNoIncluyeCuentasCompletas(CapturedOutput salida) {
        op("REGISTRADA", "SIN_CARGO", HOY);
        job.ejecutar();
        assertThat(salida.getOut()).contains("Caducidad terminada: 1 caducadas").doesNotContain("0011223344")
                .doesNotContain("987654321");
    }

    @Test
    void elDetalleDeUnaCaducadaMuestraLaCaducidadSinUsuarioYConElDetalle() throws Exception {
        UUID liberada = op("LIBERADA", "PENDIENTE", HOY);
        job.ejecutar();

        var r = enviar(HttpMethod.GET, "/operaciones/" + liberada, null, token(ana()));

        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode detalle = json.readTree(r.getBody());
        assertThat(detalle.get("estado").asText()).isEqualTo("CADUCADA");
        assertThat(detalle.get("estadoCargo").asText()).isEqualTo("SIN_CARGO");
        JsonNode ultimo = detalle.get("historial").get(detalle.get("historial").size() - 1);
        assertThat(ultimo.get("evento").asText()).isEqualTo("CADUCIDAD");
        assertThat(ultimo.get("usuarioId").isNull()).isTrue();
        assertThat(ultimo.get("detalle").asText()).isEqualTo("CARGO_NO_EJECUTADO");
    }

    @Test
    void p6DespuesDeLaCaducidadLaAnulacionEs409Caducada() throws Exception {
        UUID id = op("REGISTRADA", "SIN_CARGO", HOY);
        job.ejecutar();
        reloj.fijar(HOY.atTime(23, 45));

        var r = enviar(HttpMethod.POST, "/operaciones/" + id + "/anulacion", null, token(ana()));

        assertThat(r.getStatusCode()).as(r.getBody()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(json.readTree(r.getBody()).get("detail").asText())
                .isEqualTo("La operación está Caducada y no se puede anular");
    }
}
