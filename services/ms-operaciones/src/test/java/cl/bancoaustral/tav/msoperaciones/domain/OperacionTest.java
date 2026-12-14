package cl.bancoaustral.tav.msoperaciones.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Modifier;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OperacionTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 14);
    static final UUID EMPRESA = UUID.randomUUID();
    static final UUID ANA = UUID.randomUUID();

    static Clock a(int hora, int minuto, int segundo) {
        return Clock.fixed(LocalDateTime.of(HOY.getYear(), HOY.getMonth(), HOY.getDayOfMonth(), hora, minuto, segundo)
                .atZone(CHILE).toInstant(), CHILE);
    }

    static DatosRegistro datos(LocalDate fecha, String banco, String cuentaAbono) {
        return new DatosRegistro(EMPRESA, new Rut("76123456-0"), ANA, "0011223344", new Rut("76543210-3"),
                "Servicios Andes SpA", banco, "Banco X", cuentaAbono, new Monto(120_000_000),
                new FechaCurse(fecha), "Pago");
    }

    @Test
    void registrarDejaLaOperacionRegistradaYSinCargo() {
        Clock reloj = a(10, 0, 0);
        var op = Operacion.registrar(datos(HOY, "102", "987654321"), reloj);

        assertThat(op.estado()).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(op.estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(op.numero()).isNull();
        assertThat(op.creadoEn()).isEqualTo(reloj.instant());
    }

    @Test
    void creadoEnSeTruncaAMicrosegundosComoEnLaBase() {
        Clock conNanos = Clock.fixed(java.time.Instant.parse("2026-12-14T13:00:00.123456789Z"), CHILE);
        var op = Operacion.registrar(datos(HOY, "102", "987654321"), conNanos);
        assertThat(op.creadoEn()).isEqualTo(java.time.Instant.parse("2026-12-14T13:00:00.123456Z"));
    }

    @Test
    void elEventoDeRegistroVaDeNuloARegistradaConElUsuario() {
        var op = Operacion.registrar(datos(HOY, "102", "987654321"), a(10, 0, 0));
        var evento = op.eventoRegistro();

        assertThat(evento.operacionId()).isEqualTo(op.id());
        assertThat(evento.estadoAnterior()).isNull();
        assertThat(evento.estadoNuevo()).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(evento.evento()).isEqualTo(TipoEvento.REGISTRO);
        assertThat(evento.usuarioId()).isEqualTo(ANA);
        assertThat(evento.ocurridoEn()).isEqualTo(op.creadoEn());
    }

    @Test
    void noTieneMetodosDeEdicionRN22() {
        assertThat(Arrays.stream(Operacion.class.getDeclaredMethods())
                .filter(m -> Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()))
                .map(m -> m.getName()))
                .noneMatch(n -> n.startsWith("set") || n.startsWith("modificar") || n.startsWith("editar"));
    }

    @Test
    void conFechaDeHoyAntesDelCorteSeRegistra() {
        assertThatCode(() -> Operacion.registrar(datos(HOY, "102", "987654321"), a(15, 59, 59)))
                .doesNotThrowAnyException();
    }

    @Test
    void conFechaDeHoyDesdeLas16EsCorteHorario() {
        assertThatThrownBy(() -> Operacion.registrar(datos(HOY, "102", "987654321"), a(16, 0, 0)))
                .isInstanceOf(CorteHorarioException.class)
                .satisfies(e -> {
                    var ex = (CorteHorarioException) e;
                    assertThat(ex.codigo()).isEqualTo("CORTE_HORARIO");
                    assertThat(ex.campo()).isEqualTo("fechaCurse");
                    assertThat(ex.esDeSolicitud()).isFalse();
                });
    }

    @Test
    void desdeLas16ConFechaDeMananaSeRegistra() {
        assertThatCode(() -> Operacion.registrar(datos(HOY.plusDays(1), "102", "987654321"), a(16, 0, 0)))
                .doesNotThrowAnyException();
    }

    @Test
    void elCorteUsaLaHoraDeChile() {
        // 12:30Z = 09:30 en Chile (UTC-3): antes del corte, aunque en UTC ya pasaron las 12
        Clock manana = Clock.fixed(java.time.Instant.parse("2026-12-14T12:30:00Z"), CHILE);
        assertThatCode(() -> Operacion.registrar(datos(HOY, "102", "987654321"), manana)).doesNotThrowAnyException();
        // 02:00Z del 15 = 23:00 del 14 en Chile: sigue siendo "hoy" y ya pasó el corte
        Clock noche = Clock.fixed(java.time.Instant.parse("2026-12-15T02:00:00Z"), CHILE);
        assertThatThrownBy(() -> Operacion.registrar(datos(HOY, "102", "987654321"), noche))
                .isInstanceOf(CorteHorarioException.class);
        assertThatThrownBy(() -> Operacion.validarCorteHorario(new FechaCurse(HOY),
                ZonedDateTime.of(HOY.atTime(16, 0), CHILE))).isInstanceOf(CorteHorarioException.class);
    }

    @Test
    void bancoAustralConLaMismaCuentaEsError() {
        assertThatThrownBy(() -> Operacion.registrar(datos(HOY, "101", "0011223344"), a(10, 0, 0)))
                .isInstanceOf(CuentaAbonoIgualCargoException.class)
                .extracting(e -> ((CuentaAbonoIgualCargoException) e).campo()).isEqualTo("cuentaAbono");
    }

    @Test
    void bancoAustralConOtraCuentaDelMismoClienteSeRegistra() {
        assertThatCode(() -> Operacion.registrar(datos(HOY, "101", "0011223345"), a(10, 0, 0)))
                .doesNotThrowAnyException();
    }

    @Test
    void otroBancoConElMismoNumeroDeCuentaSeRegistra() {
        assertThatCode(() -> Operacion.registrar(datos(HOY, "102", "0011223344"), a(10, 0, 0)))
                .doesNotThrowAnyException();
    }
}
