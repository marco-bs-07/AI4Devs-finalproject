package cl.bancoaustral.tav.msoperaciones.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.application.ResultadoLiberacionOperacion.Resultado;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort.SaldoCuenta;
import cl.bancoaustral.tav.msoperaciones.application.port.out.LiberacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.CodigoRechazoLiberacion;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Liberacion;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.MotivoRechazoCore;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import cl.bancoaustral.tav.msoperaciones.domain.TipoEvento;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** HU-05: LiberarLoteUseCase y BandejaLiberacionUseCase con puertos en memoria (T3–T8, A1–A14 de la spec). */
class LiberarLoteUseCaseTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 15);
    static final Clock A_LAS_1530 = reloj(15, 30);
    static final UUID LOS_ROBLES = UUID.randomUUID();
    static final UUID PACIFICO = UUID.randomUUID();
    static final Rut RUT_LOS_ROBLES = new Rut("76123456-0");

    static final SolicitanteLiberacion ANA = new SolicitanteLiberacion(UUID.randomUUID(), LOS_ROBLES, RUT_LOS_ROBLES,
            Set.of("REGISTRAR", "LIBERAR", "CONSULTAR", "ANULAR"));
    static final SolicitanteLiberacion BRUNO = new SolicitanteLiberacion(UUID.randomUUID(), LOS_ROBLES,
            RUT_LOS_ROBLES, Set.of("FIRMAR", "CONSULTAR"));
    static final SolicitanteLiberacion CARLA = new SolicitanteLiberacion(UUID.randomUUID(), LOS_ROBLES,
            RUT_LOS_ROBLES, Set.of("FIRMAR", "LIBERAR", "CONSULTAR"));

    static Clock reloj(int hora, int minuto) {
        return Clock.fixed(LocalDateTime.of(2026, 12, 15, hora, minuto).atZone(CHILE).toInstant(), CHILE);
    }

    /** Repositorio con control de versión, como la base. */
    static class RepositorioEnMemoria implements LiberacionRepositoryPort {
        final Map<UUID, Operacion> operaciones = new LinkedHashMap<>();
        final List<EventoHistorial> eventos = new ArrayList<>();
        int lecturas;
        /** Antes de guardar: permite simular que otra transacción ganó la carrera o que la base falla. */
        java.util.function.Consumer<Liberacion> antesDeGuardar = l -> {};

        Operacion agregar(String cuenta, long monto, EstadoOperacion estado, LocalDate fecha, UUID empresa) {
            var datos = new DatosRegistro(empresa, RUT_LOS_ROBLES, UUID.randomUUID(), cuenta, new Rut("76543210-3"),
                    "Servicios Andes SpA", "102", "Banco Cordillera", "987654321", new Monto(monto),
                    new FechaCurse(fecha), null);
            Instant creada = A_LAS_1530.instant().minusSeconds(86_400);
            var op = new Operacion(UUID.randomUUID(), 1000L + operaciones.size(), datos, estado,
                    EstadoCargo.SIN_CARGO, creada, creada, "Gerencia General", 2);
            operaciones.put(op.id(), op);
            return op;
        }

        Operacion firmada(String cuenta, long monto, LocalDate fecha) {
            return agregar(cuenta, monto, EstadoOperacion.FIRMADA, fecha, LOS_ROBLES);
        }

        Operacion deHoy(String cuenta) {
            return firmada(cuenta, 10_000_000, HOY);
        }

        Operacion actual(Operacion op) {
            return operaciones.get(op.id());
        }

        @Override
        public Optional<Operacion> buscar(UUID id, UUID empresaId) {
            lecturas++;
            return Optional.ofNullable(operaciones.get(id)).filter(o -> o.datos().empresaId().equals(empresaId));
        }

        @Override
        public void guardar(Liberacion liberacion, int versionLeida) {
            antesDeGuardar.accept(liberacion);
            UUID id = liberacion.operacion().id();
            if (operaciones.get(id).version() != versionLeida) {
                throw new ConflictoDeVersionException(id);
            }
            operaciones.put(id, liberacion.operacion());
            if (liberacion.evento() != null) {
                eventos.add(liberacion.evento());
            }
        }

        @Override
        public List<Operacion> bandeja(UUID empresaId, LocalDate desde) {
            return operaciones.values().stream()
                    .filter(o -> o.datos().empresaId().equals(empresaId) && o.estado() == EstadoOperacion.FIRMADA
                            && o.estadoCargo() == EstadoCargo.SIN_CARGO
                            && !o.datos().fechaCurse().valor().isBefore(desde))
                    .toList();
        }
    }

    /** Core con los escenarios de las cuentas de Los Robles (readme §1.4): 3345 saldo, 3346 bloqueada, 3347 timeout. */
    static class CoreEnMemoria implements CargoPort {
        final Map<String, ResultadoCargo> porCuenta = new HashMap<>(Map.of(
                "0011223345", ResultadoCargo.SALDO_INSUFICIENTE,
                "0011223346", ResultadoCargo.CUENTA_BLOQUEADA,
                "0011223347", ResultadoCargo.INCIERTO));
        final List<UUID> cargos = new ArrayList<>();
        final List<UUID> reversas = new ArrayList<>();
        ResultadoReversa reversa = ResultadoReversa.NO_APLICA;
        boolean reversaFalla;
        Runnable alCargar = () -> {};

        @Override
        public ResultadoCargo cargar(UUID idOperacion, String cuenta, long monto) {
            cargos.add(idOperacion);
            alCargar.run();
            return porCuenta.getOrDefault(cuenta, ResultadoCargo.OK);
        }

        @Override
        public ResultadoReversa reversar(UUID idOperacion) {
            reversas.add(idOperacion);
            if (reversaFalla) {
                throw new ServicioNoDisponibleException("sim-core-cuentas");
            }
            return reversa;
        }
    }

    /** Fuente de tiempo del presupuesto: solo avanza cuando el core falso "tarda". */
    static final class TiempoManual implements InstantSource {
        Instant ahora = Instant.parse("2026-12-15T18:30:00Z");

        @Override
        public Instant instant() {
            return ahora;
        }
    }

    final RepositorioEnMemoria repo = new RepositorioEnMemoria();
    final CoreEnMemoria core = new CoreEnMemoria();
    final TiempoManual tiempo = new TiempoManual();

    LiberarLoteUseCase casoDeUso(Clock reloj) {
        return new LiberarLoteUseCase(repo, core, reloj, tiempo, Duration.ofSeconds(8));
    }

    final LiberarLoteUseCase casoDeUso = casoDeUso(A_LAS_1530);

    ResultadoLiberacionOperacion liberarUna(Operacion op) {
        return casoDeUso.ejecutar(ANA, List.of(op.id())).resultados().getFirst();
    }

    List<TipoEvento> eventosDe(Operacion op) {
        return repo.eventos.stream().filter(e -> e.operacionId().equals(op.id())).map(EventoHistorial::evento)
                .toList();
    }

    // --- Gherkin E1–E8 ---

    @Test
    void e1LiberacionDelDiaDentroDelHorarioQuedaLiberadaAplicado() {
        var op = repo.firmada("0011223344", 120_000_000, HOY);

        var r = liberarUna(op);

        assertThat(r.resultado()).isEqualTo(Resultado.LIBERADA);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.LIBERADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.APLICADO);
        assertThat(r.codigoError()).isNull();
        assertThat(r.mensaje()).isNull();
        assertThat(core.cargos).containsExactly(op.id());
        assertThat(core.reversas).isEmpty();
        assertThat(repo.actual(op).estadoCargo()).isEqualTo(EstadoCargo.APLICADO);
        assertThat(repo.actual(op).usuarioLiberacionId()).isEqualTo(ANA.usuarioId());
        assertThat(eventosDe(op)).containsExactly(TipoEvento.LIBERACION);
    }

    @Test
    void e2CorteHorarioALas16SeRechazaYPermaneceFirmadaSinEvento() {
        var op = repo.deHoy("0011223344");

        var r = casoDeUso(reloj(16, 0)).ejecutar(ANA, List.of(op.id())).resultados().getFirst();

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.CORTE_HORARIO);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(repo.actual(op)).isSameAs(op);
        assertThat(repo.eventos).isEmpty();
        assertThat(core.cargos).isEmpty();
    }

    @Test
    void e3FechaFuturaALas22QuedaLiberadaPendienteSinLlamarAlCore() {
        var op = repo.firmada("0011223344", 10_000_000, HOY.plusDays(3));

        var r = casoDeUso(reloj(22, 0)).ejecutar(ANA, List.of(op.id())).resultados().getFirst();

        assertThat(r.resultado()).isEqualTo(Resultado.LIBERADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.PENDIENTE);
        assertThat(r.fechaCurse()).isEqualTo(HOY.plusDays(3));
        assertThat(core.cargos).isEmpty();
        assertThat(core.reversas).isEmpty();
        assertThat(eventosDe(op)).containsExactly(TipoEvento.LIBERACION);
        assertThat(repo.eventos.getFirst().detalle()).isEqualTo("CARGO_PENDIENTE");
    }

    @Test
    void e4SaldoInsuficienteQuedaRechazadaSinReversa() {
        var op = repo.deHoy("0011223345");

        var r = liberarUna(op);

        assertThat(r.resultado()).isEqualTo(Resultado.RECHAZADA);
        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.SALDO_INSUFICIENTE);
        assertThat(r.mensaje()).isEqualTo("Saldo insuficiente en la cuenta cargo");
        assertThat(r.estado()).isEqualTo(EstadoOperacion.RECHAZADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.RECHAZADO);
        assertThat(core.reversas).isEmpty();
        assertThat(repo.actual(op).motivoRechazo()).isEqualTo(MotivoRechazoCore.SALDO_INSUFICIENTE);
        assertThat(eventosDe(op)).containsExactly(TipoEvento.RECHAZO_CORE);
    }

    @Test
    void e5CuentaBloqueadaQuedaRechazadaSinReversa() {
        var r = liberarUna(repo.deHoy("0011223346"));

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.CUENTA_BLOQUEADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.RECHAZADO);
        assertThat(core.reversas).isEmpty();
    }

    @Test
    void e6TimeoutInstruyeLaReversaUnaSolaVezYQuedaRechazadaReversadoSinReintento() {
        var op = repo.deHoy("0011223347");

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.TIMEOUT_CORE);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.RECHAZADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.REVERSADO);
        assertThat(core.cargos).containsExactly(op.id());
        assertThat(core.reversas).containsExactly(op.id());
        assertThat(repo.actual(op).motivoRechazo()).isEqualTo(MotivoRechazoCore.TIMEOUT_CORE);
    }

    @Test
    void e6ConReversaRealTambienQuedaReversado() {
        core.reversa = CargoPort.ResultadoReversa.REVERSADA;
        assertThat(liberarUna(repo.deHoy("0011223347")).estadoCargo()).isEqualTo(EstadoCargo.REVERSADO);
    }

    @Test
    void e7LoteMixtoInformaCadaUnaEnElOrdenDelRequest() {
        var ok = repo.deHoy("0011223344");
        var saldo = repo.deHoy("0011223345");

        var lote = casoDeUso.ejecutar(ANA, List.of(ok.id(), saldo.id()));

        assertThat(lote.resultados()).extracting(ResultadoLiberacionOperacion::operacionId)
                .containsExactly(ok.id(), saldo.id());
        assertThat(lote.resultados()).extracting(ResultadoLiberacionOperacion::resultado)
                .containsExactly(Resultado.LIBERADA, Resultado.RECHAZADA);
        assertThat(lote.resultados().get(1).codigoError()).isEqualTo(CodigoRechazoLiberacion.SALDO_INSUFICIENTE);
        assertThat(lote.total()).isEqualTo(2);
        assertThat(lote.exitosas()).isEqualTo(1);
        assertThat(lote.rechazadas()).isEqualTo(1);
    }

    @Test
    void e8UnaFirmaParcialEsEstadoInvalidoSinAfectarAlResto() {
        var parcial = repo.agregar("0011223344", 10_000_000, EstadoOperacion.FIRMA_PARCIAL, HOY, LOS_ROBLES);
        var ok = repo.deHoy("0011223344");

        var lote = casoDeUso.ejecutar(ANA, List.of(parcial.id(), ok.id()));

        assertThat(lote.resultados().getFirst().codigoError()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO);
        assertThat(lote.resultados().get(1).resultado()).isEqualTo(Resultado.LIBERADA);
        assertThat(repo.actual(parcial)).isSameAs(parcial);
        assertThat(core.cargos).containsExactly(ok.id());
    }

    // --- Reglas locales y propuestos ---

    @Test
    void fechaVencidaEsEstadoInvalidoSinCoreNiEvento() {
        var op = repo.firmada("0011223344", 10_000_000, HOY.minusDays(1));

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO);
        assertThat(r.mensaje()).isEqualTo("La fecha de curse ya pasó");
        assertThat(core.cargos).isEmpty();
        assertThat(repo.eventos).isEmpty();
    }

    @Test
    void a12OtraEmpresaOInexistenteSonNoEncontradaConCamposNulosYSinCargo() {
        var dePacifico = repo.agregar("0022334455", 10_000_000, EstadoOperacion.FIRMADA, HOY, PACIFICO);

        var lote = casoDeUso.ejecutar(ANA, List.of(dePacifico.id(), UUID.randomUUID()));

        assertThat(lote.resultados()).allSatisfy(r -> {
            assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.OPERACION_NO_ENCONTRADA);
            assertThat(r.numero()).isNull();
            assertThat(r.estado()).isNull();
            assertThat(r.estadoCargo()).isNull();
            assertThat(r.fechaCurse()).isNull();
        });
        assertThat(core.cargos).isEmpty();
    }

    @Test
    void a14CarlaConLiberarLiberaUnaOperacionQueEllaFirmo() {
        var op = repo.deHoy("0011223344");
        var r = casoDeUso.ejecutar(CARLA, List.of(op.id())).resultados().getFirst();
        assertThat(r.resultado()).isEqualTo(Resultado.LIBERADA);
    }

    @Test
    void t8SinLiberarEs403SinLeerNiCargar() {
        var op = repo.deHoy("0011223344");
        assertThatThrownBy(() -> casoDeUso.ejecutar(BRUNO, List.of(op.id())))
                .isInstanceOf(SinFuncionalidadException.class);
        assertThat(repo.lecturas).isZero();
        assertThat(core.cargos).isEmpty();
    }

    @Test
    void a13LoteVacioDeOnceConNuloORepetidoEsInvalidoAntesDeLeer() {
        var op = repo.deHoy("0011223344");
        var once = IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();
        var conNulo = new ArrayList<UUID>();
        conNulo.add(null);
        for (List<UUID> lote : List.of(List.<UUID>of(), once, conNulo, List.of(op.id(), op.id()))) {
            assertThatThrownBy(() -> casoDeUso.ejecutar(ANA, lote)).isInstanceOf(LoteInvalidoException.class);
        }
        assertThatThrownBy(() -> casoDeUso.ejecutar(ANA, null)).isInstanceOf(LoteInvalidoException.class);
        assertThat(repo.lecturas).isZero();
    }

    @Test
    void a4LoteDeDiezSanosEnOrdenConResumenQueSumaAplicadasYPendientes() {
        var ops = IntStream.range(0, 10)
                .mapToObj(i -> repo.firmada("0011223344", 1_000_000, i % 2 == 0 ? HOY : HOY.plusDays(1)))
                .toList();

        var lote = casoDeUso.ejecutar(ANA, ops.stream().map(Operacion::id).toList());

        assertThat(lote.resultados()).extracting(ResultadoLiberacionOperacion::operacionId)
                .containsExactlyElementsOf(ops.stream().map(Operacion::id).toList());
        assertThat(lote.exitosas()).isEqualTo(10);
        assertThat(lote.resultados()).extracting(ResultadoLiberacionOperacion::estadoCargo)
                .containsOnly(EstadoCargo.APLICADO, EstadoCargo.PENDIENTE);
        assertThat(core.cargos).hasSize(5);
    }

    // --- Core: resultados deterministas, inciertos y no enviados (T4, T5, A1, A2, A6, A10, A11) ---

    @Test
    void t4SiLaReversaFallaQuedaRechazadaTimeoutConCargoEnProceso() {
        core.reversaFalla = true;
        var op = repo.deHoy("0011223347");

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.TIMEOUT_CORE);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.RECHAZADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        // Cargo indeterminado: no se dice "se instruyó su reversa" ni se invita a reintentar
        assertThat(r.mensaje()).isEqualTo("Resultado del cargo en verificación, no reintente");
        assertThat(core.cargos).hasSize(1);
        assertThat(core.reversas).hasSize(1);
        assertThat(repo.actual(op).estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
    }

    @Test
    void a10UnaExcepcionInesperadaDelCoreSeTrataComoIncierta() {
        var op = repo.deHoy("0011223344");
        core.alCargar = () -> {
            throw new IllegalStateException("cuerpo ilegible");
        };

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.TIMEOUT_CORE);
        assertThat(core.reversas).containsExactly(op.id());
    }

    @Test
    void a11YaReversadoEsTimeoutReversadoSinLlamarALaReversa() {
        core.porCuenta.put("0011223344", CargoPort.ResultadoCargo.YA_REVERSADO);

        var r = liberarUna(repo.deHoy("0011223344"));

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.TIMEOUT_CORE);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.REVERSADO);
        assertThat(core.reversas).isEmpty();
    }

    @Test
    void cuentaNoEncontradaVuelveASinCargoSinReversa() {
        core.porCuenta.put("0011223344", CargoPort.ResultadoCargo.CUENTA_NO_ENCONTRADA);
        var op = repo.deHoy("0011223344");

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        // Vuelve a la bandeja: conserva el mensaje que invita a reintentar
        assertThat(r.mensaje()).isEqualTo(CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE.mensaje());
        assertThat(repo.actual(op).estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(core.reversas).isEmpty();
    }

    @Test
    void cargoInconsistenteQuedaEnProcesoSinReversa() {
        core.porCuenta.put("0011223344", CargoPort.ResultadoCargo.INCONSISTENTE);
        var op = repo.deHoy("0011223344");

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        assertThat(r.mensaje()).isEqualTo(ResultadoLiberacionOperacion.MENSAJE_CARGO_EN_VERIFICACION);
        assertThat(repo.actual(op).estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        assertThat(core.reversas).isEmpty();
    }

    @Test
    void t5NoEnviadoVuelveASinCargoYCortocircuitaSoloLasDeHoy() {
        core.porCuenta.put("0011223344", CargoPort.ResultadoCargo.NO_ENVIADO);
        var primera = repo.deHoy("0011223344");
        var otraDeHoy = repo.deHoy("0011223345");
        var futura = repo.firmada("0011223344", 1_000_000, HOY.plusDays(1));
        var vencida = repo.firmada("0011223344", 1_000_000, HOY.minusDays(1));

        var lote = casoDeUso.ejecutar(ANA, List.of(primera.id(), otraDeHoy.id(), futura.id(), vencida.id()));

        assertThat(lote.resultados()).extracting(ResultadoLiberacionOperacion::codigoError).containsExactly(
                CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE, CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE,
                null, CodigoRechazoLiberacion.ESTADO_INVALIDO);
        assertThat(core.cargos).containsExactly(primera.id());
        assertThat(core.reversas).isEmpty();
        assertThat(repo.actual(primera).estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(repo.actual(otraDeHoy)).isSameAs(otraDeHoy);
        assertThat(repo.actual(futura).estadoCargo()).isEqualTo(EstadoCargo.PENDIENTE);
    }

    // --- Presupuesto (T6, A7, A8) ---

    @Test
    void t6AgotadoElPresupuestoLasRestantesNoSeLeenNiSeCargan() {
        var ops = IntStream.range(0, 10).mapToObj(i -> repo.deHoy("0011223344")).toList();
        // El core tarda 3 s por cargo: 0 → 3 → 6 → 9 s; la cuarta empieza fuera de los 8 s
        core.alCargar = () -> tiempo.ahora = tiempo.ahora.plusSeconds(3);

        var lote = casoDeUso.ejecutar(ANA, ops.stream().map(Operacion::id).toList());

        assertThat(lote.resultados()).extracting(ResultadoLiberacionOperacion::resultado).containsExactly(
                Resultado.LIBERADA, Resultado.LIBERADA, Resultado.LIBERADA, Resultado.RECHAZADA,
                Resultado.RECHAZADA, Resultado.RECHAZADA, Resultado.RECHAZADA, Resultado.RECHAZADA,
                Resultado.RECHAZADA, Resultado.RECHAZADA);
        assertThat(lote.resultados().subList(3, 10)).allSatisfy(r -> {
            assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
            assertThat(r.numero()).isNull();
        });
        assertThat(core.cargos).hasSize(3);
        assertThat(repo.lecturas).isEqualTo(3);
        assertThat(repo.actual(ops.get(3)).estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
    }

    @Test
    void a7EnElBordeExactoDelPresupuestoSeSigueYPasadoNo() {
        var primera = repo.deHoy("0011223344");
        var segunda = repo.deHoy("0011223344");
        var tercera = repo.deHoy("0011223344");
        // 8 s exactos tras la primera (se sigue); 1 ms más tras la segunda (se agota)
        var avances = new java.util.ArrayDeque<>(List.of(Duration.ofSeconds(8), Duration.ofMillis(1)));
        core.alCargar = () -> tiempo.ahora = tiempo.ahora.plus(avances.poll());

        var lote = casoDeUso.ejecutar(ANA, List.of(primera.id(), segunda.id(), tercera.id()));

        assertThat(lote.resultados()).extracting(ResultadoLiberacionOperacion::resultado)
                .containsExactly(Resultado.LIBERADA, Resultado.LIBERADA, Resultado.RECHAZADA);
    }

    @Test
    void a8UnaOperacionYaEnProcesoSeTerminaAunqueSeAgoteElPresupuestoDuranteElCargo() {
        var op = repo.deHoy("0011223347");
        core.alCargar = () -> tiempo.ahora = tiempo.ahora.plusSeconds(30);

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.TIMEOUT_CORE);
        assertThat(core.reversas).containsExactly(op.id());
        assertThat(repo.actual(op).estadoCargo()).isEqualTo(EstadoCargo.REVERSADO);
    }

    // --- Concurrencia y fallas de la base (T7, A5, A9) ---

    @Test
    void t7ConflictoAlPasarAEnProcesoReleeYEsEstadoInvalidoSinLlamarAlCore() {
        var op = repo.deHoy("0011223344");
        repo.antesDeGuardar = l -> {
            repo.antesDeGuardar = x -> {};
            // Otra liberación ganó: la operación ya está EN_PROCESO con otra versión
            repo.operaciones.put(op.id(), op.iniciarCargo(UUID.randomUUID(), A_LAS_1530.instant()).operacion());
        };

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO);
        assertThat(core.cargos).isEmpty();
    }

    @Test
    void dosConflictosSeguidosEsEstadoInvalido() {
        var op = repo.firmada("0011223344", 1_000_000, HOY.plusDays(1));
        repo.antesDeGuardar = l -> {
            var o = repo.operaciones.get(op.id());
            repo.operaciones.put(op.id(), new Operacion(o.id(), o.numero(), o.datos(), o.estado(), o.estadoCargo(),
                    o.creadoEn(), o.actualizadoEn(), o.grupoFirmaCompleta(), o.version() + 1));
        };

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.ESTADO_INVALIDO);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.FIRMADA);
    }

    @Test
    void unaFallaDeLaBaseAlLeerSoloAfectaASuOperacion() {
        var rota = repo.deHoy("0011223344");
        var sana = repo.deHoy("0011223344");
        var falla = new RepositorioEnMemoria() {
            @Override
            public Optional<Operacion> buscar(UUID id, UUID empresaId) {
                if (id.equals(rota.id())) {
                    throw new IllegalStateException("pool agotado");
                }
                return repo.buscar(id, empresaId);
            }

            @Override
            public void guardar(Liberacion liberacion, int versionLeida) {
                repo.guardar(liberacion, versionLeida);
            }
        };

        var lote = new LiberarLoteUseCase(falla, core, A_LAS_1530, tiempo, Duration.ofSeconds(8))
                .ejecutar(ANA, List.of(rota.id(), sana.id()));

        assertThat(lote.resultados().getFirst().codigoError())
                .isEqualTo(CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
        assertThat(lote.resultados().getFirst().numero()).isNull();
        assertThat(lote.resultados().get(1).resultado()).isEqualTo(Resultado.LIBERADA);
    }

    @Test
    void a9SiFallaElGuardadoDelResultadoQuedaEnProcesoYSeInformaServicioNoDisponible() {
        var op = repo.deHoy("0011223344");
        repo.antesDeGuardar = l -> {
            if (l.operacion().estadoCargo() == EstadoCargo.APLICADO) {
                throw new IllegalStateException("statement_timeout");
            }
        };

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        assertThat(r.mensaje()).isEqualTo(ResultadoLiberacionOperacion.MENSAJE_CARGO_EN_VERIFICACION);
        assertThat(repo.actual(op).estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        assertThat(core.cargos).hasSize(1);
        assertThat(core.reversas).isEmpty();
    }

    @Test
    void a5SiFallaLaVueltaASinCargoQuedaEnProceso() {
        core.porCuenta.put("0011223344", CargoPort.ResultadoCargo.NO_ENVIADO);
        var op = repo.deHoy("0011223344");
        repo.antesDeGuardar = l -> {
            if (l.operacion().estadoCargo() == EstadoCargo.SIN_CARGO) {
                throw new IllegalStateException("la base se cayó");
            }
        };

        var r = liberarUna(op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoLiberacion.SERVICIO_NO_DISPONIBLE);
        assertThat(r.estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
        assertThat(repo.actual(op).estadoCargo()).isEqualTo(EstadoCargo.EN_PROCESO);
    }

    // --- Bandeja (decisiones 2 y 3) ---

    static class CuentasEnMemoria implements CuentasPort {
        List<SaldoCuenta> saldos = List.of(new SaldoCuenta("0011223344", 2_000_000_000L, false),
                new SaldoCuenta("0011223346", 500_000_000L, true));
        boolean caido;
        Rut consultado;

        @Override
        public Set<String> cuentasDe(Rut rutTitular) {
            throw new AssertionError("La bandeja usa saldosDe");
        }

        @Override
        public List<SaldoCuenta> saldosDe(Rut rutTitular) {
            consultado = rutTitular;
            if (caido) {
                throw new ServicioNoDisponibleException("sim-core-cuentas");
            }
            return saldos;
        }
    }

    final CuentasEnMemoria cuentas = new CuentasEnMemoria();

    BandejaLiberacion bandeja(Clock reloj) {
        return new BandejaLiberacionUseCase(repo, cuentas, reloj).ejecutar(ANA);
    }

    @Test
    void bandejaAntesDelCorteConSaldosYLasDeHoyLiberables() {
        var hoy = repo.deHoy("0011223344");
        var futura = repo.firmada("0011223344", 1_000_000, HOY.plusDays(2));
        repo.firmada("0011223344", 1_000_000, HOY.minusDays(1));

        var b = bandeja(reloj(15, 59));

        assertThat(b.corteHorario()).isFalse();
        assertThat(b.operaciones()).extracting(l -> l.operacion().id()).containsExactly(hoy.id(), futura.id());
        assertThat(b.operaciones()).allSatisfy(l -> assertThat(l.liberableAhora()).isTrue());
        assertThat(b.saldos()).extracting(SaldoCuenta::bloqueada).containsExactly(false, true);
        assertThat(cuentas.consultado).isEqualTo(RUT_LOS_ROBLES);
    }

    @Test
    void bandejaDesdeLas16MuestraLasDeHoyNoLiberablesYElAvisoDeCorte() {
        var hoy = repo.deHoy("0011223344");
        var futura = repo.firmada("0011223344", 1_000_000, HOY.plusDays(2));

        var b = bandeja(reloj(16, 0));

        assertThat(b.corteHorario()).isTrue();
        assertThat(b.operaciones()).extracting(l -> l.operacion().id(), BandejaLiberacion.Liberable::liberableAhora)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(hoy.id(), false),
                        org.assertj.core.groups.Tuple.tuple(futura.id(), true));
    }

    @Test
    void bandejaSinSaldosSiElCoreNoRespondePeroConLasOperaciones() {
        cuentas.caido = true;
        repo.deHoy("0011223344");

        var b = bandeja(reloj(10, 0));

        assertThat(b.saldos()).isNull();
        assertThat(b.operaciones()).hasSize(1);
    }

    @Test
    void bandejaSinLiberarEs403() {
        assertThatThrownBy(() -> new BandejaLiberacionUseCase(repo, cuentas, A_LAS_1530).ejecutar(BRUNO))
                .isInstanceOf(SinFuncionalidadException.class);
    }
}
