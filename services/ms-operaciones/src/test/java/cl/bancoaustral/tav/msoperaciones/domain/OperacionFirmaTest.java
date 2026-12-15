package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** HU-04: validaciones locales y transiciones de la firma (T1, T2, T16). */
class OperacionFirmaTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 15);
    static final UUID CARLA = UUID.randomUUID();
    static final UUID DIEGO = UUID.randomUUID();
    static final Firmante FIRMANTE_CARLA = new Firmante(CARLA, new Rut("15975346-8"));

    static Instant a(LocalDate dia, int hora, int minuto, int segundo) {
        return LocalDateTime.of(dia.getYear(), dia.getMonth(), dia.getDayOfMonth(), hora, minuto, segundo)
                .atZone(CHILE).toInstant();
    }

    static Operacion operacion(EstadoOperacion estado, LocalDate fecha) {
        var datos = new DatosRegistro(UUID.randomUUID(), new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                new Monto(120_000_000), new FechaCurse(fecha), null);
        Instant creada = a(HOY, 9, 0, 0);
        return new Operacion(UUID.randomUUID(), 1000L, datos, estado, EstadoCargo.SIN_CARGO, creada, creada, null, 3);
    }

    static Firma firmaDe(Operacion op, UUID usuario) {
        return new Firma(UUID.randomUUID(), op.id(), usuario, new Rut("16482937-5"), TipoFirma.PARCIAL, null,
                a(HOY, 9, 30, 0));
    }

    @Test
    void registradaYFirmaParcialDeFechaFuturaSonFirmables() {
        assertThat(operacion(EstadoOperacion.REGISTRADA, HOY.plusDays(1))
                .rechazoDeFirma(CARLA, List.of(), a(HOY, 10, 0, 0))).isEmpty();
        var parcial = operacion(EstadoOperacion.FIRMA_PARCIAL, HOY.plusDays(1));
        assertThat(parcial.rechazoDeFirma(CARLA, List.of(firmaDe(parcial, DIEGO)), a(HOY, 10, 0, 0))).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = EstadoOperacion.class, names = {"FIRMADA", "LIBERADA", "RECHAZADA", "ANULADA", "CADUCADA"})
    void otrosEstadosNoAdmitenFirma(EstadoOperacion estado) {
        var rechazo = operacion(estado, HOY.plusDays(1)).rechazoDeFirma(CARLA, List.of(), a(HOY, 10, 0, 0));

        assertThat(rechazo).contains(RechazoFirma.de(CodigoRechazoFirma.ESTADO_INVALIDO));
    }

    @Test
    void elMismoUsuarioNoFirmaDosVeces() {
        var op = operacion(EstadoOperacion.FIRMA_PARCIAL, HOY.plusDays(1));

        assertThat(op.rechazoDeFirma(CARLA, List.of(firmaDe(op, CARLA)), a(HOY, 10, 0, 0)))
                .contains(RechazoFirma.de(CodigoRechazoFirma.FIRMA_DUPLICADA));
    }

    @Test
    void fechaVencidaEsEstadoInvalidoConSuMensaje() {
        var rechazo = operacion(EstadoOperacion.REGISTRADA, HOY.minusDays(1))
                .rechazoDeFirma(CARLA, List.of(), a(HOY, 0, 0, 0));

        assertThat(rechazo).contains(new RechazoFirma(CodigoRechazoFirma.ESTADO_INVALIDO, "La fecha de curse ya pasó"));
    }

    @Test
    void fechaDeHoyHastaLas155959YNoDesdeLas1600() {
        var op = operacion(EstadoOperacion.REGISTRADA, HOY);

        assertThat(op.rechazoDeFirma(CARLA, List.of(), a(HOY, 15, 59, 59))).isEmpty();
        assertThat(op.rechazoDeFirma(CARLA, List.of(), a(HOY, 16, 0, 0)))
                .contains(RechazoFirma.de(CodigoRechazoFirma.CORTE_HORARIO));
    }

    @Test
    void laFechaSeEvaluaEnChileYNoEnUtc() {
        // 23:30 del 15 en Chile = 02:30 del 16 en UTC: la fecha de hoy sigue siendo el 15 → corte, no vencida
        Instant noche = Instant.parse("2026-12-16T02:30:00Z");
        assertThat(operacion(EstadoOperacion.REGISTRADA, HOY).rechazoDeFirma(CARLA, List.of(), noche))
                .contains(RechazoFirma.de(CodigoRechazoFirma.CORTE_HORARIO));
        assertThat(Operacion.primeraFechaFirmable(noche)).isEqualTo(HOY.plusDays(1));
    }

    @Test
    void fechaDeMananaSeFirmaALas2359() {
        assertThat(operacion(EstadoOperacion.REGISTRADA, HOY.plusDays(1))
                .rechazoDeFirma(CARLA, List.of(), a(HOY, 23, 59, 59))).isEmpty();
    }

    @Test
    void precedenciaEstadoDuplicadaFechaCorte() {
        var firmada = operacion(EstadoOperacion.FIRMADA, HOY.minusDays(1));
        assertThat(firmada.rechazoDeFirma(CARLA, List.of(firmaDe(firmada, CARLA)), a(HOY, 17, 0, 0)))
                .get().extracting(RechazoFirma::codigo).isEqualTo(CodigoRechazoFirma.ESTADO_INVALIDO);

        var parcialHoy = operacion(EstadoOperacion.FIRMA_PARCIAL, HOY);
        assertThat(parcialHoy.rechazoDeFirma(CARLA, List.of(firmaDe(parcialHoy, CARLA)), a(HOY, 16, 0, 0)))
                .get().extracting(RechazoFirma::codigo).isEqualTo(CodigoRechazoFirma.FIRMA_DUPLICADA);

        var registradaAyer = operacion(EstadoOperacion.REGISTRADA, HOY.minusDays(1));
        assertThat(registradaAyer.rechazoDeFirma(CARLA, List.of(), a(HOY, 16, 0, 0))).get()
                .extracting(RechazoFirma::mensaje).isEqualTo(RechazoFirma.FECHA_VENCIDA);
    }

    @Test
    void primeraFechaFirmableEsHoyAntesDelCorteYMananaDesdeElCorte() {
        assertThat(Operacion.primeraFechaFirmable(a(HOY, 15, 59, 59))).isEqualTo(HOY);
        assertThat(Operacion.primeraFechaFirmable(a(HOY, 16, 0, 0))).isEqualTo(HOY.plusDays(1));
    }

    @Test
    void firmaParcialDejaFirmaParcialSinGrupoCompletado() {
        var op = operacion(EstadoOperacion.REGISTRADA, HOY.plusDays(1));
        var ahora = a(HOY, 10, 0, 0);

        var r = op.firmar(FIRMANTE_CARLA, new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_PARCIAL, "Directorio"),
                ahora);

        assertThat(r.operacion().estado()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL);
        assertThat(r.operacion().grupoFirmaCompleta()).isNull();
        assertThat(r.operacion().version()).isEqualTo(4);
        assertThat(r.operacion().actualizadoEn()).isEqualTo(ahora);
        assertThat(r.firma().resultado()).isEqualTo(TipoFirma.PARCIAL);
        assertThat(r.firma().grupoCompletado()).isNull();
        assertThat(r.firma().rutFirmante()).isEqualTo(new Rut("15975346-8"));
        assertThat(r.evento()).extracting(EventoHistorial::estadoAnterior, EventoHistorial::estadoNuevo,
                EventoHistorial::evento, EventoHistorial::usuarioId)
                .containsExactly(EstadoOperacion.REGISTRADA, EstadoOperacion.FIRMA_PARCIAL, TipoEvento.FIRMA, CARLA);
    }

    @Test
    void firmaCompletaDesdeFirmaParcialDejaFirmadaConElGrupo() {
        var op = operacion(EstadoOperacion.FIRMA_PARCIAL, HOY.plusDays(1));

        var r = op.firmar(FIRMANTE_CARLA, new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_COMPLETA, "Directorio"),
                a(HOY, 10, 0, 0));

        assertThat(r.operacion().estado()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(r.operacion().grupoFirmaCompleta()).isEqualTo("Directorio");
        assertThat(r.firma().resultado()).isEqualTo(TipoFirma.COMPLETA);
        assertThat(r.firma().grupoCompletado()).isEqualTo("Directorio");
        assertThat(r.evento().estadoAnterior()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL);
        assertThat(r.evento().detalle()).isEqualTo("Grupo Directorio");
    }

    @Test
    void unRechazoNoAplicaUnaFirma() {
        var op = operacion(EstadoOperacion.REGISTRADA, HOY.plusDays(1));

        assertThatThrownBy(() -> op.firmar(FIRMANTE_CARLA,
                new EvaluacionPoderes(ResultadoEvaluacion.MONTO_EXCEDIDO, null), a(HOY, 10, 0, 0)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void eventoDeRechazoNoCambiaElEstadoYLlevaElCodigo() {
        var op = operacion(EstadoOperacion.FIRMA_PARCIAL, HOY.plusDays(1));

        var evento = op.eventoFirmaRechazada(CARLA, CodigoRechazoFirma.MONTO_EXCEDIDO, a(HOY, 10, 0, 0));

        assertThat(evento).extracting(EventoHistorial::estadoAnterior, EventoHistorial::estadoNuevo,
                EventoHistorial::evento, EventoHistorial::detalle)
                .containsExactly(EstadoOperacion.FIRMA_PARCIAL, EstadoOperacion.FIRMA_PARCIAL,
                        TipoEvento.FIRMA_RECHAZADA, "MONTO_EXCEDIDO");
        assertThat(op.version()).isEqualTo(3);
    }

    @Test
    void unaEvaluacionAceptadaExigeGrupoYUnRechazoLoDescarta() {
        assertThatThrownBy(() -> new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_COMPLETA, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_PARCIAL, " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new EvaluacionPoderes(ResultadoEvaluacion.SIN_PODERES, "X").grupo()).isNull();
    }
}
