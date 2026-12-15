package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** HU-05: reglas locales y transiciones de la liberación (T1, T2 y D1–D8 de la spec). */
class OperacionLiberacionTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 15);
    static final UUID ANA = UUID.randomUUID();

    static Instant enChile(LocalDate dia, int hora, int minuto, int segundo, int nanos) {
        return LocalDateTime.of(dia.getYear(), dia.getMonth(), dia.getDayOfMonth(), hora, minuto, segundo, nanos)
                .atZone(CHILE).toInstant();
    }

    static Instant enChile(LocalDate dia, int hora, int minuto) {
        return enChile(dia, hora, minuto, 0, 0);
    }

    static Operacion operacion(EstadoOperacion estado, EstadoCargo cargo, LocalDate fecha) {
        var datos = new DatosRegistro(UUID.randomUUID(), new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                new Monto(120_000_000), new FechaCurse(fecha), null);
        Instant creada = enChile(HOY.minusDays(2), 10, 0);
        return new Operacion(UUID.randomUUID(), 1024L, datos, estado, cargo, creada, creada, "Directorio", 3);
    }

    static Operacion firmada(LocalDate fecha) {
        return operacion(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, fecha);
    }

    // --- T1 · rechazoDeLiberacion ---

    @Test
    void rn16HoyAntesDeLas16SeLiberaConCargoInmediato() {
        var op = firmada(HOY);
        Instant ahora = enChile(HOY, 15, 30);
        assertThat(op.rechazoDeLiberacion(ahora)).isEmpty();
        assertThat(op.requiereCargoInmediato(ahora)).isTrue();
    }

    @Test
    void rn16BordeDelCorte15595999999LiberableY1600CorteHorario() {
        var op = firmada(HOY);
        assertThat(op.rechazoDeLiberacion(enChile(HOY, 15, 59, 59, 999_999_000))).isEmpty();
        assertThat(op.rechazoDeLiberacion(enChile(HOY, 16, 0)))
                .hasValueSatisfying(r -> assertThat(r.codigo()).isEqualTo(CodigoRechazoLiberacion.CORTE_HORARIO));
    }

    @Test
    void rn17FechaFuturaSeLiberaALas22SinCargoInmediato() {
        // Gherkin E3: FIRMADA con fecha 2026-10-30, a las 22:00 del 2026-10-26
        var op = firmada(LocalDate.of(2026, 10, 30));
        Instant ahora = enChile(LocalDate.of(2026, 10, 26), 22, 0);
        assertThat(op.rechazoDeLiberacion(ahora)).isEmpty();
        assertThat(op.requiereCargoInmediato(ahora)).isFalse();
    }

    @Test
    void fechaVencidaEsEstadoInvalidoConMensajePropio() {
        var r = firmada(HOY.minusDays(1)).rechazoDeLiberacion(enChile(HOY, 9, 0));
        assertThat(r).hasValueSatisfying(x -> {
            assertThat(x.codigo()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO);
            assertThat(x.mensaje()).isEqualTo("La fecha de curse ya pasó");
        });
    }

    @Test
    void d1ElCorteSeEvaluaEnHoraDeChileEnVeranoYEnInvierno() {
        // 19:00 UTC = 16:00 en verano (UTC-3) y 15:00 en invierno (UTC-4)
        var verano = firmada(LocalDate.of(2026, 12, 14));
        assertThat(verano.rechazoDeLiberacion(Instant.parse("2026-12-14T19:00:00Z")))
                .hasValueSatisfying(r -> assertThat(r.codigo()).isEqualTo(CodigoRechazoLiberacion.CORTE_HORARIO));
        var invierno = firmada(LocalDate.of(2026, 7, 14));
        assertThat(invierno.rechazoDeLiberacion(Instant.parse("2026-07-14T19:00:00Z"))).isEmpty();
    }

    @Test
    void d2LasDosYMediaUtcDelDiaSiguienteSiguenSiendoHoyEnChile() {
        // 02:30 UTC del 15 = 23:30 del 14 en Chile: es corte, no vencida
        var op = firmada(LocalDate.of(2026, 12, 14));
        assertThat(op.rechazoDeLiberacion(Instant.parse("2026-12-15T02:30:00Z")))
                .hasValueSatisfying(r -> assertThat(r.codigo()).isEqualTo(CodigoRechazoLiberacion.CORTE_HORARIO));
    }

    @Test
    void d3AMedianocheLaDeHoyEsCargoInmediatoYLaDeAyerVencida() {
        Instant medianoche = enChile(HOY, 0, 0);
        assertThat(firmada(HOY).rechazoDeLiberacion(medianoche)).isEmpty();
        assertThat(firmada(HOY).requiereCargoInmediato(medianoche)).isTrue();
        assertThat(firmada(HOY.minusDays(1)).rechazoDeLiberacion(medianoche))
                .hasValueSatisfying(r -> assertThat(r.mensaje()).isEqualTo("La fecha de curse ya pasó"));
    }

    @ParameterizedTest
    @EnumSource(value = EstadoOperacion.class, names = "FIRMADA", mode = EnumSource.Mode.EXCLUDE)
    void d5UnEstadoDistintoDeFirmadaEsEstadoInvalidoAunqueEsteVencida(EstadoOperacion estado) {
        var r = operacion(estado, EstadoCargo.SIN_CARGO, HOY.minusDays(3)).rechazoDeLiberacion(enChile(HOY, 9, 0));
        assertThat(r).hasValueSatisfying(x -> {
            assertThat(x.codigo()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO);
            assertThat(x.mensaje()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO.mensaje());
        });
    }

    @ParameterizedTest
    @EnumSource(value = EstadoCargo.class, names = "SIN_CARGO", mode = EnumSource.Mode.EXCLUDE)
    void d6FirmadaConUnCargoYaIniciadoEsEstadoInvalido(EstadoCargo cargo) {
        assertThat(operacion(EstadoOperacion.FIRMADA, cargo, HOY).rechazoDeLiberacion(enChile(HOY, 9, 0)))
                .hasValueSatisfying(r -> assertThat(r.codigo()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO));
    }

    // --- T2 · transiciones ---

    @Test
    void fechaFuturaQuedaLiberadaConCargoPendienteYEventoLiberacion() {
        var op = firmada(HOY.plusDays(2));
        Instant ahora = enChile(HOY, 22, 0, 0, 123_456_789);

        var lib = op.liberarConCargoPendiente(ANA, ahora);

        var liberada = lib.operacion();
        assertThat(liberada.estado()).isEqualTo(EstadoOperacion.LIBERADA);
        assertThat(liberada.estadoCargo()).isEqualTo(EstadoCargo.PENDIENTE);
        assertThat(liberada.usuarioLiberacionId()).isEqualTo(ANA);
        assertThat(liberada.liberadaEn()).isEqualTo(enChile(HOY, 22, 0, 0, 123_456_000));
        assertThat(liberada.version()).isEqualTo(4);
        assertThat(liberada.grupoFirmaCompleta()).isEqualTo("Directorio");
        assertThat(lib.evento().evento()).isEqualTo(TipoEvento.LIBERACION);
        assertThat(lib.evento().estadoAnterior()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(lib.evento().estadoNuevo()).isEqualTo(EstadoOperacion.LIBERADA);
        assertThat(lib.evento().detalle()).isEqualTo("CARGO_PENDIENTE");
        assertThat(lib.evento().usuarioId()).isEqualTo(ANA);
    }

    @Test
    void iniciarCargoEsFirmadaEnProcesoSinEventoYConQuienLibera() {
        var lib = firmada(HOY).iniciarCargo(ANA, enChile(HOY, 10, 0));

        assertThat(lib.evento()).isNull();
        assertThat(lib.operacion().estado()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(lib.operacion().estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        assertThat(lib.operacion().usuarioLiberacionId()).isEqualTo(ANA);
        assertThat(lib.operacion().version()).isEqualTo(4);
    }

    @Test
    void e1CargoOkQuedaLiberadaAplicado() {
        var enProceso = firmada(HOY).iniciarCargo(ANA, enChile(HOY, 15, 30)).operacion();

        var lib = enProceso.aplicarCargo(enChile(HOY, 15, 30, 1, 0));

        assertThat(lib.operacion().estado()).isEqualTo(EstadoOperacion.LIBERADA);
        assertThat(lib.operacion().estadoCargo()).isEqualTo(EstadoCargo.APLICADO);
        assertThat(lib.operacion().version()).isEqualTo(5);
        assertThat(lib.operacion().liberadaEn()).isEqualTo(enChile(HOY, 15, 30));
        assertThat(lib.evento().evento()).isEqualTo(TipoEvento.LIBERACION);
        assertThat(lib.evento().detalle()).isEqualTo("CARGO_APLICADO");
        assertThat(lib.evento().usuarioId()).isEqualTo(ANA);
    }

    @Test
    void e4SaldoInsuficienteQuedaRechazadaRechazadoConEventoRechazoCore() {
        var enProceso = firmada(HOY).iniciarCargo(ANA, enChile(HOY, 10, 0)).operacion();

        var lib = enProceso.rechazarPorCore(MotivoRechazoCore.SALDO_INSUFICIENTE, EstadoCargo.RECHAZADO,
                enChile(HOY, 10, 0, 1, 0));

        var op = lib.operacion();
        assertThat(op.estado()).isEqualTo(EstadoOperacion.RECHAZADA);
        assertThat(op.estadoCargo()).isEqualTo(EstadoCargo.RECHAZADO);
        assertThat(op.motivoRechazo()).isEqualTo(MotivoRechazoCore.SALDO_INSUFICIENTE);
        assertThat(op.usuarioLiberacionId()).isEqualTo(ANA);
        assertThat(op.liberadaEn()).isEqualTo(enChile(HOY, 10, 0));
        assertThat(op.grupoFirmaCompleta()).isEqualTo("Directorio");
        assertThat(lib.evento().evento()).isEqualTo(TipoEvento.RECHAZO_CORE);
        assertThat(lib.evento().estadoAnterior()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(lib.evento().estadoNuevo()).isEqualTo(EstadoOperacion.RECHAZADA);
        assertThat(lib.evento().detalle()).isEqualTo("SALDO_INSUFICIENTE");
    }

    @Test
    void e6TimeoutConReversaQuedaRechazadaReversadoYSiLaReversaFallaEnProceso() {
        var enProceso = firmada(HOY).iniciarCargo(ANA, enChile(HOY, 10, 0)).operacion();

        var reversada = enProceso.rechazarPorCore(MotivoRechazoCore.TIMEOUT_CORE, EstadoCargo.REVERSADO,
                enChile(HOY, 10, 0, 4, 0)).operacion();
        var indeterminada = enProceso.rechazarPorCore(MotivoRechazoCore.TIMEOUT_CORE, EstadoCargo.EN_PROCESO,
                enChile(HOY, 10, 0, 4, 0)).operacion();

        assertThat(reversada.estado()).isEqualTo(EstadoOperacion.RECHAZADA);
        assertThat(reversada.estadoCargo()).isEqualTo(EstadoCargo.REVERSADO);
        assertThat(indeterminada.estado()).isEqualTo(EstadoOperacion.RECHAZADA);
        assertThat(indeterminada.estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        assertThat(indeterminada.motivoRechazo()).isEqualTo(MotivoRechazoCore.TIMEOUT_CORE);
    }

    @Test
    void volverASinCargoDejaLaOperacionLiberableOtraVez() {
        var enProceso = firmada(HOY).iniciarCargo(ANA, enChile(HOY, 10, 0)).operacion();

        var vuelta = enProceso.volverASinCargo(enChile(HOY, 10, 0, 2, 0));

        assertThat(vuelta.evento()).isNull();
        assertThat(vuelta.operacion().estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(vuelta.operacion().usuarioLiberacionId()).isNull();
        assertThat(vuelta.operacion().liberadaEn()).isNull();
        assertThat(vuelta.operacion().version()).isEqualTo(5);
        assertThat(vuelta.operacion().rechazoDeLiberacion(enChile(HOY, 10, 1))).isEmpty();
    }

    @Test
    void d8MotivoYEstadoDeCargoIncompatiblesNoSeAceptan() {
        var enProceso = firmada(HOY).iniciarCargo(ANA, enChile(HOY, 10, 0)).operacion();
        Instant ahora = enChile(HOY, 10, 1);
        assertThatThrownBy(() -> enProceso.rechazarPorCore(MotivoRechazoCore.SALDO_INSUFICIENTE,
                EstadoCargo.REVERSADO, ahora)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> enProceso.rechazarPorCore(MotivoRechazoCore.TIMEOUT_CORE, EstadoCargo.RECHAZADO,
                ahora)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> enProceso.rechazarPorCore(MotivoRechazoCore.CUENTA_BLOQUEADA, EstadoCargo.APLICADO,
                ahora)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void lasTransicionesExigenElEstadoDeCargoCorrecto() {
        var sinCargo = firmada(HOY);
        Instant ahora = enChile(HOY, 10, 0);
        assertThatThrownBy(() -> sinCargo.aplicarCargo(ahora)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> sinCargo.volverASinCargo(ahora)).isInstanceOf(IllegalStateException.class);
        var enProceso = sinCargo.iniciarCargo(ANA, ahora).operacion();
        assertThatThrownBy(() -> enProceso.iniciarCargo(ANA, ahora)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> enProceso.liberarConCargoPendiente(ANA, ahora))
                .isInstanceOf(IllegalStateException.class);
        var registrada = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        assertThatThrownBy(() -> registrada.iniciarCargo(ANA, ahora)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void laFirmaConservaLosDatosDeLiberacion() {
        // La firma reconstruye la operación: no debe perder los campos nuevos (aunque sean nulos antes de liberar)
        var op = operacion(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        var firmada = op.firmar(new Firmante(UUID.randomUUID(), new Rut("13579246-2")),
                new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_COMPLETA, "Gerencia General"),
                enChile(HOY, 9, 0)).operacion();
        assertThat(firmada.motivoRechazo()).isNull();
        assertThat(firmada.usuarioLiberacionId()).isNull();
        assertThat(firmada.liberadaEn()).isNull();
    }
}
