package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** HU-07: reglas de la anulación (RN-20, D3, E6) y la transición a ANULADA. */
class OperacionAnulacionTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 16);
    static final UUID ANA = UUID.randomUUID();
    static final Set<EstadoOperacion> ANULABLES =
            EnumSet.of(EstadoOperacion.REGISTRADA, EstadoOperacion.FIRMA_PARCIAL, EstadoOperacion.FIRMADA);

    static Instant enChile(LocalDate dia, int hora, int minuto) {
        return LocalDateTime.of(dia.getYear(), dia.getMonth(), dia.getDayOfMonth(), hora, minuto).atZone(CHILE)
                .toInstant();
    }

    static Operacion operacion(EstadoOperacion estado, EstadoCargo cargo, LocalDate fecha) {
        var datos = new DatosRegistro(UUID.randomUUID(), new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                new Monto(120_000_000), new FechaCurse(fecha), null);
        Instant creada = enChile(HOY.minusDays(2), 10, 0);
        return new Operacion(UUID.randomUUID(), 1024L, datos, estado, cargo, creada, creada, "Directorio", 3,
                null, null, null);
    }

    static Stream<Arguments> matrizEstadoPorCargo() {
        return Stream.of(EstadoOperacion.values())
                .flatMap(e -> Stream.of(EstadoCargo.values()).map(c -> Arguments.of(e, c)));
    }

    @ParameterizedTest(name = "{0} / {1}")
    @MethodSource("matrizEstadoPorCargo")
    void rn20SoloSeAnulanRegistradaFirmaParcialYFirmadaSinCargo(EstadoOperacion estado, EstadoCargo cargo) {
        var rechazo = operacion(estado, cargo, HOY.plusDays(3)).rechazoDeAnulacion(enChile(HOY, 10, 0));
        boolean anulable = ANULABLES.contains(estado) && cargo == EstadoCargo.SIN_CARGO;
        assertThat(rechazo.isEmpty()).isEqualTo(anulable);
    }

    @Test
    void elEstadoTienePrecedenciaSobreElCargoYLaFecha() {
        var op = operacion(EstadoOperacion.RECHAZADA, EstadoCargo.EN_PROCESO, HOY.minusDays(1));
        assertThat(op.rechazoDeAnulacion(enChile(HOY, 10, 0)))
                .hasValue("La operación está Rechazada y no se puede anular");
    }

    @Test
    void elCargoTienePrecedenciaSobreLaFecha() {
        var op = operacion(EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO, HOY.minusDays(1));
        assertThat(op.rechazoDeAnulacion(enChile(HOY, 10, 0))).hasValue("La operación tiene un cargo en curso");
    }

    @Test
    void textosDeLosEstadosNoAnulables() {
        Instant ahora = enChile(HOY, 10, 0);
        assertThat(operacion(EstadoOperacion.LIBERADA, EstadoCargo.APLICADO, HOY).rechazoDeAnulacion(ahora))
                .hasValue("La operación está Liberada y no se puede anular");
        assertThat(operacion(EstadoOperacion.LIBERADA, EstadoCargo.PENDIENTE, HOY.plusDays(1))
                .rechazoDeAnulacion(ahora)).hasValue("La operación está Liberada y no se puede anular");
        assertThat(operacion(EstadoOperacion.ANULADA, EstadoCargo.SIN_CARGO, HOY).rechazoDeAnulacion(ahora))
                .hasValue("La operación está Anulada y no se puede anular");
        assertThat(operacion(EstadoOperacion.CADUCADA, EstadoCargo.SIN_CARGO, HOY).rechazoDeAnulacion(ahora))
                .hasValue("La operación está Caducada y no se puede anular");
    }

    @Test
    void legibleConvierteElEnumAlTextoDeLaUi() {
        assertThat(Operacion.legible(EstadoOperacion.FIRMA_PARCIAL)).isEqualTo("Firma parcial");
        assertThat(Operacion.legible(EstadoOperacion.LIBERADA)).isEqualTo("Liberada");
    }

    @Test
    void d3FechaDeAyerNoSeAnula() {
        var op = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.minusDays(1));
        assertThat(op.rechazoDeAnulacion(enChile(HOY, 0, 0))).hasValue("La fecha de curse ya pasó");
    }

    @Test
    void d3HoyYHoyMas15SonAnulables() {
        Instant ahora = enChile(HOY, 10, 0);
        assertThat(operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY).rechazoDeAnulacion(ahora))
                .isEmpty();
        assertThat(operacion(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, HOY.plusDays(15))
                .rechazoDeAnulacion(ahora)).isEmpty();
    }

    @Test
    void d3LaFechaSeEvaluaEnHoraDeChile() {
        // 23:30 del 15 en Chile = 02:30 UTC del 16: en Chile todavía es el 15, la fecha del 15 sigue vigente
        var op = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.minusDays(1));
        assertThat(op.rechazoDeAnulacion(enChile(HOY.minusDays(1), 23, 30))).isEmpty();
    }

    @Test
    void e6SinCorteHorarioALas1559Las1600YLas2359() {
        var op = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        assertThat(op.rechazoDeAnulacion(enChile(HOY, 15, 59))).isEmpty();
        assertThat(op.rechazoDeAnulacion(enChile(HOY, 16, 0))).isEmpty();
        assertThat(op.rechazoDeAnulacion(enChile(HOY, 23, 59))).isEmpty();
    }

    @Test
    void anularDejaAnuladaConVersionInstanteYEventoSinDetalle() {
        var op = operacion(EstadoOperacion.FIRMA_PARCIAL, EstadoCargo.SIN_CARGO, HOY);
        Instant ahora = enChile(HOY, 16, 30).plusNanos(123_456_789);

        Anulacion a = op.anular(ANA, ahora);

        Operacion anulada = a.operacion();
        assertThat(anulada.estado()).isEqualTo(EstadoOperacion.ANULADA);
        assertThat(anulada.estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(anulada.version()).isEqualTo(4);
        assertThat(anulada.actualizadoEn()).isEqualTo(enChile(HOY, 16, 30).plusNanos(123_456_000));
        assertThat(anulada.creadoEn()).isEqualTo(op.creadoEn());
        assertThat(anulada.grupoFirmaCompleta()).isEqualTo("Directorio");
        assertThat(anulada.datos()).isEqualTo(op.datos());
        assertThat(anulada.id()).isEqualTo(op.id());
        assertThat(anulada.numero()).isEqualTo(1024L);

        EventoHistorial e = a.evento();
        assertThat(e.operacionId()).isEqualTo(op.id());
        assertThat(e.evento()).isEqualTo(TipoEvento.ANULACION);
        assertThat(e.estadoAnterior()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL);
        assertThat(e.estadoNuevo()).isEqualTo(EstadoOperacion.ANULADA);
        assertThat(e.usuarioId()).isEqualTo(ANA);
        assertThat(e.detalle()).isNull();
        assertThat(e.ocurridoEn()).isEqualTo(anulada.actualizadoEn());
    }

    @Test
    void anularNoModificaLaOriginal() {
        var op = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        op.anular(ANA, enChile(HOY, 10, 0));
        assertThat(op.estado()).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(op.version()).isEqualTo(3);
    }

    @Test
    void anularUnaNoAnulableLanza() {
        var liberada = operacion(EstadoOperacion.LIBERADA, EstadoCargo.APLICADO, HOY);
        assertThatThrownBy(() -> liberada.anular(ANA, enChile(HOY, 10, 0)))
                .isInstanceOf(IllegalStateException.class);
        var vencida = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.minusDays(1));
        assertThatThrownBy(() -> vencida.anular(ANA, enChile(HOY, 10, 0)))
                .isInstanceOf(IllegalStateException.class);
    }
}
