package cl.bancoaustral.tav.msoperaciones.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.application.port.out.BancoConsultado;
import cl.bancoaustral.tav.msoperaciones.application.port.out.BancosPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CalendarioPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.OperacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.BancoNoParticipaException;
import cl.bancoaustral.tav.msoperaciones.domain.CorteHorarioException;
import cl.bancoaustral.tav.msoperaciones.domain.CuentaAbonoIgualCargoException;
import cl.bancoaustral.tav.msoperaciones.domain.CuentaNoPerteneceException;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaFueraDeRangoException;
import cl.bancoaustral.tav.msoperaciones.domain.FechaNoHabilException;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import cl.bancoaustral.tav.msoperaciones.domain.SolicitudInvalidaException;
import cl.bancoaustral.tav.msoperaciones.domain.TipoEvento;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/** Caso de uso con puertos falsos que registran las llamadas, para verificar el orden de las validaciones. */
class RegistrarOperacionUseCaseTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final UUID ANA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    static final UUID LOS_ROBLES = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    static final Solicitante SOLICITANTE = new Solicitante(ANA, LOS_ROBLES, new Rut("76123456-0"), Set.of("REGISTRAR"));

    final List<String> llamadas = new ArrayList<>();
    Supplier<Boolean> habil = () -> true;
    Supplier<Optional<BancoConsultado>> banco = () -> Optional.of(new BancoConsultado("102", "Banco Cordillera", true, true));
    Supplier<Set<String>> cuentas = () -> Set.of("0011223344", "0011223345");
    Operacion guardada;
    EventoHistorial eventoGuardado;
    Clock reloj = Clock.fixed(LocalDateTime.of(2026, 12, 14, 10, 15, 30).atZone(CHILE).toInstant(), CHILE);

    RegistrarOperacionUseCase casoDeUso() {
        CalendarioPort calendario = fecha -> {
            llamadas.add("feriados " + fecha);
            return habil.get();
        };
        BancosPort bancos = codigo -> {
            llamadas.add("bancos " + codigo);
            return banco.get();
        };
        CuentasPort core = new CuentasPort() {
            @Override
            public Set<String> cuentasDe(Rut rut) {
                llamadas.add("cuentas " + rut);
                return cuentas.get();
            }

            @Override
            public java.util.List<SaldoCuenta> saldosDe(Rut rut) {
                throw new AssertionError("El registro no consulta saldos");
            }
        };
        OperacionRepositoryPort repositorio = (op, evento) -> {
            llamadas.add("guardar");
            guardada = op;
            eventoGuardado = evento;
            return new Operacion(op.id(), 1000L, op.datos(), op.estado(), op.estadoCargo(), op.creadoEn(),
                    op.actualizadoEn());
        };
        return new RegistrarOperacionUseCase(calendario, bancos, core, repositorio, reloj, Duration.ofSeconds(5));
    }

    static SolicitudRegistro solicitud(String fecha, String banco, String cuentaAbono) {
        return new SolicitudRegistro("0011223344", "76543210-3", "Servicios Andes SpA", banco, cuentaAbono,
                120_000_000L, fecha, "Pago proveedor", List.of());
    }

    static SolicitudRegistro feliz() {
        return solicitud("2026-12-15", "102", "987654321");
    }

    @Test
    void registroFelizGuardaOperacionEHistorialConLosDatosDelContexto() {
        var op = casoDeUso().ejecutar(SOLICITANTE, feliz());

        assertThat(llamadas).containsExactly("feriados 2026-12-15", "bancos 102", "cuentas 76123456-0", "guardar");
        assertThat(op.numero()).isEqualTo(1000L);
        assertThat(op.estado()).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(op.estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(op.datos().empresaId()).isEqualTo(LOS_ROBLES);
        assertThat(op.datos().rutEmpresa().valor()).isEqualTo("76123456-0");
        assertThat(op.datos().usuarioId()).isEqualTo(ANA);
        assertThat(op.datos().bancoAbonoNombre()).isEqualTo("Banco Cordillera");
        assertThat(eventoGuardado.evento()).isEqualTo(TipoEvento.REGISTRO);
        assertThat(eventoGuardado.operacionId()).isEqualTo(guardada.id());
        assertThat(eventoGuardado.usuarioId()).isEqualTo(ANA);
    }

    @Test
    void sinFuncionalidadRegistrarRechazaAntesDeLlamarANadieRN07() {
        var bruno = new Solicitante(UUID.randomUUID(), LOS_ROBLES, new Rut("76123456-0"), Set.of("FIRMAR", "CONSULTAR"));

        assertThatThrownBy(() -> casoDeUso().ejecutar(bruno, feliz())).isInstanceOf(SinFuncionalidadException.class);
        assertThatThrownBy(() -> casoDeUso().autorizar(bruno)).isInstanceOf(SinFuncionalidadException.class);
        assertThat(llamadas).isEmpty();
    }

    @Test
    void camposInvalidosNoLlamanAOtrosServicios() {
        var mala = new SolicitudRegistro("0011223344", "76543210-9", "Servicios", "102", "1", 0L, "2026-12-15",
                null, List.of());

        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, mala)).isInstanceOf(SolicitudInvalidaException.class);
        assertThat(llamadas).isEmpty();
    }

    @Test
    void fechaFueraDeRangoNoConsultaElCalendario() {
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, solicitud("2026-12-30", "102", "1")))
                .isInstanceOf(SolicitudInvalidaException.class);
        assertThat(llamadas).isEmpty();
    }

    @Test
    void corteHorarioYCuentaIgualSeValidanSinLlamarANadie() {
        reloj = Clock.fixed(LocalDateTime.of(2026, 12, 14, 16, 0).atZone(CHILE).toInstant(), CHILE);
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, solicitud("2026-12-14", "102", "1")))
                .isInstanceOf(CorteHorarioException.class);
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, solicitud("2026-12-15", "101", "0011223344")))
                .isInstanceOf(CuentaAbonoIgualCargoException.class);
        assertThat(llamadas).isEmpty();
    }

    @Test
    void desdeLas16ConFechaDeMananaSeRegistra() {
        reloj = Clock.fixed(LocalDateTime.of(2026, 12, 14, 16, 0).atZone(CHILE).toInstant(), CHILE);
        assertThat(casoDeUso().ejecutar(SOLICITANTE, feliz()).numero()).isEqualTo(1000L);
    }

    @Test
    void fechaNoHabilNoConsultaBancosNiCuentas() {
        habil = () -> false;
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, feliz())).isInstanceOf(FechaNoHabilException.class);
        assertThat(llamadas).containsExactly("feriados 2026-12-15");
    }

    @Test
    void calendarioNoDisponibleEsFechaFueraDeRango() {
        habil = () -> {
            throw new FechaFueraDeRangoException();
        };
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, feliz()))
                .isInstanceOf(FechaFueraDeRangoException.class);
        assertThat(guardada).isNull();
    }

    @Test
    void bancoInexistenteNoVigenteOSinLbtrNoParticipa() {
        for (Optional<BancoConsultado> b : List.of(Optional.<BancoConsultado>empty(),
                Optional.of(new BancoConsultado("107", "Boreal", false, true)),
                Optional.of(new BancoConsultado("106", "Andino", true, false)))) {
            llamadas.clear();
            banco = () -> b;
            assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, feliz()))
                    .isInstanceOf(BancoNoParticipaException.class);
            assertThat(llamadas).containsExactly("feriados 2026-12-15", "bancos 102");
        }
        assertThat(guardada).isNull();
    }

    @Test
    void cuentaAjenaNoPertenece() {
        cuentas = () -> Set.of("0022334455");
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, feliz()))
                .isInstanceOf(CuentaNoPerteneceException.class);
        assertThat(guardada).isNull();
    }

    @Test
    void servicioCaidoCortaLaSecuenciaYNoPersiste() {
        banco = () -> {
            throw new ServicioNoDisponibleException("ms-bancos");
        };
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, feliz()))
                .isInstanceOf(ServicioNoDisponibleException.class);
        assertThat(llamadas).containsExactly("feriados 2026-12-15", "bancos 102");
        assertThat(guardada).isNull();
    }

    @Test
    void duplicadosPermitidos() {
        var caso = casoDeUso();
        var primera = caso.ejecutar(SOLICITANTE, feliz());
        var segunda = caso.ejecutar(SOLICITANTE, feliz());
        assertThat(primera.id()).isNotEqualTo(segunda.id());
    }

    @Test
    void laFechaDeHoyEsLaDeChile() {
        // 02:30Z del 15 = 23:30 del 14 en Chile: hoy+15 = 29-12; el 30 queda fuera
        reloj = Clock.fixed(java.time.Instant.parse("2026-12-15T02:30:00Z"), CHILE);
        assertThat(LocalDate.now(reloj)).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, solicitud("2026-12-30", "102", "1")))
                .isInstanceOf(SolicitudInvalidaException.class);
    }

    /** Reloj que avanza lo indicado cada vez que se consulta (simula consultas remotas lentas). */
    static Clock relojQueAvanza(Instant inicio, Duration paso) {
        return new Clock() {
            private Instant ahora = inicio;

            @Override
            public ZoneId getZone() {
                return CHILE;
            }

            @Override
            public Clock withZone(ZoneId zona) {
                return this;
            }

            @Override
            public Instant instant() {
                Instant actual = ahora;
                ahora = ahora.plus(paso);
                return actual;
            }
        };
    }

    @Test
    void siSeAgotaElPresupuestoNoGuardaYEs503() {
        reloj = relojQueAvanza(LocalDateTime.of(2026, 12, 14, 10, 0).atZone(CHILE).toInstant(), Duration.ofSeconds(6));

        assertThatThrownBy(() -> casoDeUso().ejecutar(SOLICITANTE, feliz()))
                .isInstanceOf(ServicioNoDisponibleException.class);
        assertThat(llamadas).doesNotContain("guardar");
        assertThat(guardada).isNull();
    }

    @Test
    void dentroDelPresupuestoGuarda() {
        reloj = relojQueAvanza(LocalDateTime.of(2026, 12, 14, 10, 0).atZone(CHILE).toInstant(), Duration.ofSeconds(1));
        assertThat(casoDeUso().ejecutar(SOLICITANTE, feliz()).numero()).isEqualTo(1000L);
    }
}
