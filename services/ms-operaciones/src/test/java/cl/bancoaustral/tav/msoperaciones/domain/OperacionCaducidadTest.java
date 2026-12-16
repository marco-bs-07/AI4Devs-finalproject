package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** HU-08: reglas de la caducidad (RN-21, D5, P1-P4) y la transición a CADUCADA. */
class OperacionCaducidadTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 15);
    static final Instant A_LAS_2330 = enChile(HOY, 23, 30, 0);
    static final UUID BRUNO = UUID.randomUUID();
    static final Set<EstadoOperacion> SIN_LIBERAR =
            EnumSet.of(EstadoOperacion.REGISTRADA, EstadoOperacion.FIRMA_PARCIAL, EstadoOperacion.FIRMADA);

    static Instant enChile(LocalDate dia, int hora, int minuto, int segundo) {
        return LocalDateTime.of(dia.getYear(), dia.getMonth(), dia.getDayOfMonth(), hora, minuto, segundo)
                .atZone(CHILE).toInstant();
    }

    static Operacion operacion(EstadoOperacion estado, EstadoCargo cargo, LocalDate fecha) {
        return operacion(estado, cargo, fecha, null, null);
    }

    static Operacion operacion(EstadoOperacion estado, EstadoCargo cargo, LocalDate fecha, UUID libero,
            Instant liberadaEn) {
        var datos = new DatosRegistro(UUID.randomUUID(), new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                new Monto(120_000_000), new FechaCurse(fecha), null);
        Instant creada = enChile(HOY.minusDays(3), 10, 0, 0);
        return new Operacion(UUID.randomUUID(), 1024L, datos, estado, cargo, creada, creada, "Directorio", 4,
                null, libero, liberadaEn);
    }

    static Stream<Arguments> matrizCompleta() {
        return Stream.of(EstadoOperacion.values()).flatMap(e -> Stream.of(EstadoCargo.values())
                .flatMap(c -> Stream.of(-1, 0, 1).map(d -> Arguments.of(e, c, d))));
    }

    @ParameterizedTest(name = "{0} / {1} / hoy{2}")
    @MethodSource("matrizCompleta")
    void rn21MatrizEstadoPorCargoPorFecha(EstadoOperacion estado, EstadoCargo cargo, int dias) {
        var op = operacion(estado, cargo, HOY.plusDays(dias));
        boolean esperada = dias <= 0 && ((SIN_LIBERAR.contains(estado) && cargo == EstadoCargo.SIN_CARGO)
                || (estado == EstadoOperacion.LIBERADA && cargo == EstadoCargo.PENDIENTE));
        assertThat(op.esCaducable(A_LAS_2330)).isEqualTo(esperada);
    }

    @Test
    void p2UnaFirmadaConElCargoEnProcesoNoCaduca() {
        assertThat(operacion(EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO, HOY).esCaducable(A_LAS_2330)).isFalse();
    }

    @Test
    void p3UnaRezagadaDeHaceUnMesTambienCaduca() {
        assertThat(operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.minusMonths(1))
                .esCaducable(A_LAS_2330)).isTrue();
    }

    @Test
    void hoyEsLaFechaDeChileNoLaDeUtc() {
        // 23:30 del 15 en Chile (verano, -03) = 02:30 UTC del 16: "hoy" sigue siendo el 15
        Instant utc = Instant.parse("2026-12-16T02:30:00Z");
        assertThat(utc).isEqualTo(A_LAS_2330);
        assertThat(operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.plusDays(1)).esCaducable(utc))
                .isFalse();
        assertThat(operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY).esCaducable(utc)).isTrue();
    }

    @Test
    void enInviernoLas2330SonLas0330Utc() {
        LocalDate invierno = LocalDate.of(2027, 7, 15);
        Instant utc = Instant.parse("2027-07-16T03:30:00Z");
        assertThat(utc).isEqualTo(enChile(invierno, 23, 30, 0));
        assertThat(operacion(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, invierno).esCaducable(utc)).isTrue();
        assertThat(operacion(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, invierno.plusDays(1)).esCaducable(utc))
                .isFalse();
    }

    @Test
    void bordeDeLaMedianoche() {
        var deManana = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.plusDays(1));
        assertThat(deManana.esCaducable(enChile(HOY, 23, 59, 59))).isFalse();
        assertThat(deManana.esCaducable(enChile(HOY.plusDays(1), 0, 0, 0))).isTrue();
    }

    @Test
    void caducarUnaNoLiberadaConservaElCargoYNoLlevaDetalle() {
        var op = operacion(EstadoOperacion.FIRMA_PARCIAL, EstadoCargo.SIN_CARGO, HOY);
        Instant ahora = A_LAS_2330.plusNanos(123_456_789);
        Caducidad caducidad = op.caducar(ahora);
        Operacion caducada = caducidad.operacion();

        assertThat(caducada.estado()).isEqualTo(EstadoOperacion.CADUCADA);
        assertThat(caducada.estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(caducada.version()).isEqualTo(5);
        assertThat(caducada.actualizadoEn()).isEqualTo(ahora.truncatedTo(ChronoUnit.MICROS));
        assertThat(caducada.creadoEn()).isEqualTo(op.creadoEn());
        assertThat(caducada.grupoFirmaCompleta()).isEqualTo("Directorio");
        assertThat(caducada.id()).isEqualTo(op.id());
        assertThat(caducada.numero()).isEqualTo(op.numero());
        assertThat(caducada.datos()).isEqualTo(op.datos());

        EventoHistorial evento = caducidad.evento();
        assertThat(evento.operacionId()).isEqualTo(op.id());
        assertThat(evento.evento()).isEqualTo(TipoEvento.CADUCIDAD);
        assertThat(evento.estadoAnterior()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL);
        assertThat(evento.estadoNuevo()).isEqualTo(EstadoOperacion.CADUCADA);
        assertThat(evento.usuarioId()).isNull();
        assertThat(evento.detalle()).isNull();
        assertThat(evento.ocurridoEn()).isEqualTo(caducada.actualizadoEn());
    }

    @Test
    void p1P4CaducarUnaLiberadaPendientePasaElCargoASinCargoConDetalle() {
        Instant liberadaEn = enChile(HOY.minusDays(2), 11, 0, 0);
        var op = operacion(EstadoOperacion.LIBERADA, EstadoCargo.PENDIENTE, HOY, BRUNO, liberadaEn);
        Caducidad caducidad = op.caducar(A_LAS_2330);

        assertThat(caducidad.operacion().estado()).isEqualTo(EstadoOperacion.CADUCADA);
        assertThat(caducidad.operacion().estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(caducidad.operacion().usuarioLiberacionId()).isEqualTo(BRUNO);
        assertThat(caducidad.operacion().liberadaEn()).isEqualTo(liberadaEn);
        assertThat(caducidad.evento().estadoAnterior()).isEqualTo(EstadoOperacion.LIBERADA);
        assertThat(caducidad.evento().detalle()).isEqualTo("CARGO_NO_EJECUTADO");
        assertThat(caducidad.evento().usuarioId()).isNull();
    }

    @Test
    void caducarUnaNoCaducableLanza() {
        var anulada = operacion(EstadoOperacion.ANULADA, EstadoCargo.SIN_CARGO, HOY);
        assertThatThrownBy(() -> anulada.caducar(A_LAS_2330)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no es caducable");
        var futura = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.plusDays(1));
        assertThatThrownBy(() -> futura.caducar(A_LAS_2330)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unaCaducadaYaNoEsCaducableNiAnulable() {
        Operacion caducada = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY).caducar(A_LAS_2330)
                .operacion();
        assertThat(caducada.esCaducable(A_LAS_2330)).isFalse();
        assertThat(caducada.rechazoDeAnulacion(A_LAS_2330.plusSeconds(60)))
                .hasValue("La operación está Caducada y no se puede anular");
    }
}
