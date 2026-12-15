package cl.bancoaustral.tav.msoperaciones.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.application.ResultadoFirmaOperacion.Resultado;
import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.domain.CodigoRechazoFirma;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EvaluacionPoderes;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import cl.bancoaustral.tav.msoperaciones.domain.FirmaAceptada;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.ResultadoEvaluacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import cl.bancoaustral.tav.msoperaciones.domain.TipoEvento;
import cl.bancoaustral.tav.msoperaciones.domain.TipoFirma;
import java.time.Clock;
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

/** HU-04: FirmarLoteUseCase con puertos en memoria (T3–T6, T17, T18, T20). */
class FirmarLoteUseCaseTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 15);
    static final Clock RELOJ = Clock.fixed(LocalDateTime.of(2026, 12, 15, 10, 0).atZone(CHILE).toInstant(), CHILE);
    static final UUID LOS_ROBLES = UUID.randomUUID();
    static final UUID PACIFICO = UUID.randomUUID();

    static final Rut RUT_BRUNO = new Rut("13579246-2");
    static final Rut RUT_CARLA = new Rut("15975346-8");
    static final Rut RUT_DIEGO = new Rut("16482937-5");
    static final Rut RUT_ELENA = new Rut("18765432-7");
    static final Rut RUT_FELIPE = new Rut("9876543-3");

    static SolicitanteFirma apoderado(Rut rut) {
        return new SolicitanteFirma(UUID.nameUUIDFromBytes(rut.valor().getBytes()), rut, LOS_ROBLES, "APODERADO",
                Set.of("FIRMAR", "CONSULTAR"));
    }

    static final SolicitanteFirma BRUNO = apoderado(RUT_BRUNO);
    static final SolicitanteFirma CARLA = apoderado(RUT_CARLA);
    static final SolicitanteFirma DIEGO = apoderado(RUT_DIEGO);
    static final SolicitanteFirma ELENA = apoderado(RUT_ELENA);
    static final SolicitanteFirma FELIPE = apoderado(RUT_FELIPE);

    /**
     * Simulador con los grupos de la cuenta 0011223344 del Gherkin (Gerencia General 50M individual Bruno;
     * Directorio 500M conjunto Carla y Diego; Jefatura 5M individual Elena), con el algoritmo de §2.2.
     */
    static class PoderesEnMemoria implements PoderesPort {
        record Grupo(String nombre, boolean conjunto, long limite, Set<Rut> miembros) {}

        static final List<Grupo> GRUPOS = List.of(
                new Grupo("Jefatura", false, 5_000_000, Set.of(RUT_ELENA)),
                new Grupo("Gerencia General", false, 50_000_000, Set.of(RUT_BRUNO)),
                new Grupo("Directorio", true, 500_000_000, Set.of(RUT_CARLA, RUT_DIEGO)));

        final List<List<Rut>> previosRecibidos = new ArrayList<>();
        int llamadas;
        boolean caido;

        @Override
        public EvaluacionPoderes evaluarFirma(String cuenta, long monto, Rut firmante, List<Rut> previos) {
            llamadas++;
            previosRecibidos.add(List.copyOf(previos));
            if (caido) {
                throw new ServicioNoDisponibleException("sim-firmas-poderes");
            }
            var suyos = GRUPOS.stream().filter(g -> g.miembros().contains(firmante)).toList();
            if (suyos.isEmpty()) {
                return new EvaluacionPoderes(ResultadoEvaluacion.SIN_PODERES, null);
            }
            var cubren = suyos.stream().filter(g -> g.limite() >= monto).toList();
            if (cubren.isEmpty()) {
                return new EvaluacionPoderes(ResultadoEvaluacion.MONTO_EXCEDIDO, null);
            }
            var firmaron = new java.util.HashSet<>(previos);
            firmaron.add(firmante);
            for (Grupo g : GRUPOS) {
                if (g.limite() >= monto && (g.conjunto() ? firmaron.containsAll(g.miembros())
                        : g.miembros().stream().anyMatch(firmaron::contains))) {
                    return new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_COMPLETA, g.nombre());
                }
            }
            return new EvaluacionPoderes(ResultadoEvaluacion.FIRMA_PARCIAL, cubren.getFirst().nombre());
        }
    }

    /** Repositorio con control de versión y UNIQUE (operación, usuario), como la base. */
    static class RepositorioEnMemoria implements FirmaRepositoryPort {
        final Map<UUID, Operacion> operaciones = new LinkedHashMap<>();
        final Map<UUID, List<Firma>> firmas = new HashMap<>();
        final List<EventoHistorial> eventos = new ArrayList<>();
        /** Antes de guardar, simula que otra firma ganó la carrera (las primeras N veces). */
        Runnable antesDeGuardar = () -> {};

        Operacion agregar(long monto, EstadoOperacion estado, LocalDate fecha, UUID empresa) {
            var datos = new DatosRegistro(empresa, new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                    new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                    new Monto(monto), new FechaCurse(fecha), null);
            var op = new Operacion(UUID.randomUUID(), 1000L + operaciones.size(), datos, estado,
                    EstadoCargo.SIN_CARGO, RELOJ.instant(), RELOJ.instant(), null, 0);
            operaciones.put(op.id(), op);
            firmas.put(op.id(), new ArrayList<>());
            return op;
        }

        Operacion agregar(long monto) {
            return agregar(monto, EstadoOperacion.REGISTRADA, HOY.plusDays(1), LOS_ROBLES);
        }

        void firmoAntes(Operacion op, SolicitanteFirma quien) {
            firmas.get(op.id()).add(new Firma(UUID.randomUUID(), op.id(), quien.usuarioId(), quien.rut(),
                    TipoFirma.PARCIAL, null, RELOJ.instant()));
            var actual = operaciones.get(op.id());
            operaciones.put(op.id(), new Operacion(op.id(), op.numero(), op.datos(), EstadoOperacion.FIRMA_PARCIAL,
                    op.estadoCargo(), op.creadoEn(), op.actualizadoEn(), null, actual.version() + 1));
        }

        @Override
        public Optional<OperacionConFirmas> buscar(UUID id, UUID empresaId) {
            return Optional.ofNullable(operaciones.get(id)).filter(o -> o.datos().empresaId().equals(empresaId))
                    .map(o -> new OperacionConFirmas(o, firmas.get(id)));
        }

        @Override
        public void guardarFirma(FirmaAceptada firma, int versionLeida) {
            antesDeGuardar.run();
            UUID id = firma.operacion().id();
            if (operaciones.get(id).version() != versionLeida) {
                throw new ConflictoDeVersionException(id);
            }
            if (firmas.get(id).stream().anyMatch(f -> f.usuarioId().equals(firma.firma().usuarioId()))) {
                throw new FirmaDuplicadaException(id);
            }
            operaciones.put(id, firma.operacion());
            firmas.get(id).add(firma.firma());
            eventos.add(firma.evento());
        }

        @Override
        public void registrarEvento(EventoHistorial evento) {
            eventos.add(evento);
        }

        @Override
        public List<Operacion> bandejaFirma(UUID empresaId, UUID usuarioId, LocalDate desde) {
            return List.of();
        }
    }

    final RepositorioEnMemoria repo = new RepositorioEnMemoria();
    final PoderesEnMemoria poderes = new PoderesEnMemoria();
    final FirmarLoteUseCase casoDeUso = new FirmarLoteUseCase(repo, poderes, RELOJ);

    ResultadoFirmaOperacion firmarUna(SolicitanteFirma quien, Operacion op) {
        return casoDeUso.ejecutar(quien, List.of(op.id())).resultados().getFirst();
    }

    EstadoOperacion estadoDe(Operacion op) {
        return repo.operaciones.get(op.id()).estado();
    }

    @Test
    void e1BrunoCompletaConGerenciaGeneral() {
        var op = repo.agregar(10_000_000);

        var r = firmarUna(BRUNO, op);

        assertThat(r).extracting(ResultadoFirmaOperacion::resultado, ResultadoFirmaOperacion::estado,
                ResultadoFirmaOperacion::grupo, ResultadoFirmaOperacion::numero)
                .containsExactly(Resultado.FIRMA_COMPLETA, EstadoOperacion.FIRMADA, "Gerencia General", op.numero());
        assertThat(repo.operaciones.get(op.id()).grupoFirmaCompleta()).isEqualTo("Gerencia General");
    }

    @Test
    void e2CarlaYDiegoEnDosPasos() {
        var op = repo.agregar(120_000_000);

        var primera = firmarUna(CARLA, op);
        assertThat(primera.resultado()).isEqualTo(Resultado.FIRMA_PARCIAL);
        assertThat(primera.grupo()).isEqualTo("Directorio");
        assertThat(estadoDe(op)).isEqualTo(EstadoOperacion.FIRMA_PARCIAL);

        var segunda = firmarUna(DIEGO, op);
        assertThat(segunda.resultado()).isEqualTo(Resultado.FIRMA_COMPLETA);
        assertThat(segunda.grupo()).isEqualTo("Directorio");
        assertThat(estadoDe(op)).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(poderes.previosRecibidos.getLast()).containsExactly(RUT_CARLA);
        assertThat(repo.firmas.get(op.id())).hasSize(2);
    }

    @Test
    void e3ElenaMontoExcedidoNoCambiaElEstadoYQuedaEnElHistorial() {
        var op = repo.agregar(10_000_000);

        var r = firmarUna(ELENA, op);

        assertThat(r).extracting(ResultadoFirmaOperacion::resultado, ResultadoFirmaOperacion::codigoError,
                ResultadoFirmaOperacion::mensaje, ResultadoFirmaOperacion::estado, ResultadoFirmaOperacion::grupo)
                .containsExactly(Resultado.RECHAZADA, CodigoRechazoFirma.MONTO_EXCEDIDO,
                        "El monto excede el límite de sus poderes", EstadoOperacion.REGISTRADA, null);
        assertThat(repo.operaciones.get(op.id()).version()).isZero();
        assertThat(repo.eventos).singleElement().extracting(EventoHistorial::evento, EventoHistorial::detalle)
                .containsExactly(TipoEvento.FIRMA_RECHAZADA, "MONTO_EXCEDIDO");
    }

    @Test
    void e4FelipeSinPoderes() {
        var r = firmarUna(FELIPE, repo.agregar(1_000));

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.SIN_PODERES);
        assertThat(repo.eventos).singleElement().extracting(EventoHistorial::detalle).isEqualTo("SIN_PODERES");
    }

    @Test
    void e5CarlaNoFirmaDosVecesYNoSeLlamaAlSimulador() {
        var op = repo.agregar(120_000_000);
        firmarUna(CARLA, op);
        int llamadas = poderes.llamadas;

        var r = firmarUna(CARLA, op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.FIRMA_DUPLICADA);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL);
        assertThat(poderes.llamadas).isEqualTo(llamadas);
        assertThat(repo.eventos.getLast().detalle()).isEqualTo("FIRMA_DUPLICADA");
    }

    @Test
    void e6LoteMixtoEnElOrdenDelRequest() {
        var cuarenta = repo.agregar(40_000_000);
        repo.firmoAntes(cuarenta, DIEGO);
        var cientoVeinte = repo.agregar(120_000_000);
        var ochocientos = repo.agregar(800_000_000);

        var lote = casoDeUso.ejecutar(CARLA, List.of(cuarenta.id(), cientoVeinte.id(), ochocientos.id()));

        assertThat(lote.resultados()).extracting(ResultadoFirmaOperacion::operacionId)
                .containsExactly(cuarenta.id(), cientoVeinte.id(), ochocientos.id());
        assertThat(lote.resultados()).extracting(ResultadoFirmaOperacion::resultado)
                .containsExactly(Resultado.FIRMA_COMPLETA, Resultado.FIRMA_PARCIAL, Resultado.RECHAZADA);
        assertThat(lote.resultados().get(2).codigoError()).isEqualTo(CodigoRechazoFirma.MONTO_EXCEDIDO);
        assertThat(lote).extracting(ResultadoLoteFirma::total, ResultadoLoteFirma::exitosas,
                ResultadoLoteFirma::rechazadas).containsExactly(3, 2, 1);
        assertThat(estadoDe(ochocientos)).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(repo.operaciones.get(ochocientos.id()).version()).isZero();
    }

    @Test
    void brunoCompletaConGerenciaGeneralUnaParcialDeDirectorio() {
        var op = repo.agregar(40_000_000);
        repo.firmoAntes(op, DIEGO);

        var r = firmarUna(BRUNO, op);

        assertThat(r.resultado()).isEqualTo(Resultado.FIRMA_COMPLETA);
        assertThat(r.grupo()).isEqualTo("Gerencia General");
    }

    @Test
    void otraEmpresaOInexistenteSeRespondenIgualYSinHistorial() {
        var dePacifico = repo.agregar(1_000, EstadoOperacion.REGISTRADA, HOY.plusDays(1), PACIFICO);

        var lote = casoDeUso.ejecutar(CARLA, List.of(dePacifico.id(), UUID.randomUUID()));

        assertThat(lote.resultados()).allSatisfy(r -> {
            assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.OPERACION_NO_ENCONTRADA);
            assertThat(r.numero()).isNull();
            assertThat(r.estado()).isNull();
            assertThat(r.mensaje()).isEqualTo("Operación no encontrada");
        });
        assertThat(repo.eventos).isEmpty();
        assertThat(poderes.llamadas).isZero();
    }

    @Test
    void rechazosLocalesNoLlamanAlSimuladorYQuedanEnElHistorial() {
        var firmada = repo.agregar(1_000, EstadoOperacion.FIRMADA, HOY.plusDays(1), LOS_ROBLES);
        var vencida = repo.agregar(1_000, EstadoOperacion.REGISTRADA, HOY.minusDays(1), LOS_ROBLES);

        var lote = casoDeUso.ejecutar(CARLA, List.of(firmada.id(), vencida.id()));

        assertThat(lote.resultados()).extracting(ResultadoFirmaOperacion::codigoError)
                .containsExactly(CodigoRechazoFirma.ESTADO_INVALIDO, CodigoRechazoFirma.ESTADO_INVALIDO);
        assertThat(lote.resultados().get(1).mensaje()).isEqualTo("La fecha de curse ya pasó");
        assertThat(poderes.llamadas).isZero();
        assertThat(repo.eventos).extracting(EventoHistorial::detalle)
                .containsExactly("ESTADO_INVALIDO", "ESTADO_INVALIDO");
    }

    @Test
    void corteHorarioDeHoyDesdeLas1600() {
        Clock tarde = Clock.fixed(LocalDateTime.of(2026, 12, 15, 16, 0).atZone(CHILE).toInstant(), CHILE);
        var op = repo.agregar(1_000, EstadoOperacion.REGISTRADA, HOY, LOS_ROBLES);

        var r = new FirmarLoteUseCase(repo, poderes, tarde).ejecutar(BRUNO, List.of(op.id())).resultados().getFirst();

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.CORTE_HORARIO);
        assertThat(poderes.llamadas).isZero();
    }

    @Test
    void conflictoDeVersionReintentaYReevaluaConElFirmanteNuevo() {
        var op = repo.agregar(120_000_000);
        // Diego firma entre la lectura y el guardado de Carla (una sola vez)
        repo.antesDeGuardar = () -> {
            repo.antesDeGuardar = () -> {};
            repo.firmoAntes(op, DIEGO);
        };

        var r = firmarUna(CARLA, op);

        assertThat(r.resultado()).isEqualTo(Resultado.FIRMA_COMPLETA);
        assertThat(estadoDe(op)).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(poderes.previosRecibidos).containsExactly(List.of(), List.of(RUT_DIEGO));
        assertThat(repo.firmas.get(op.id())).hasSize(2);
        assertThat(repo.eventos).extracting(EventoHistorial::evento).containsExactly(TipoEvento.FIRMA);
    }

    @Test
    void dosConflictosSeguidosEsEstadoInvalido() {
        var op = repo.agregar(120_000_000);
        repo.antesDeGuardar = () -> repo.operaciones.put(op.id(), withVersion(repo.operaciones.get(op.id())));

        var r = firmarUna(CARLA, op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.ESTADO_INVALIDO);
        assertThat(poderes.llamadas).isEqualTo(2);
        assertThat(repo.firmas.get(op.id())).isEmpty();
        assertThat(repo.eventos).extracting(EventoHistorial::evento).containsExactly(TipoEvento.FIRMA_RECHAZADA);
    }

    private static Operacion withVersion(Operacion o) {
        return new Operacion(o.id(), o.numero(), o.datos(), o.estado(), o.estadoCargo(), o.creadoEn(),
                o.actualizadoEn(), o.grupoFirmaCompleta(), o.version() + 1);
    }

    @Test
    void unaViolacionDeUnicidadEsFirmaDuplicada() {
        var op = repo.agregar(120_000_000);
        repo.antesDeGuardar = () -> {
            repo.antesDeGuardar = () -> {};
            repo.firmas.get(op.id()).add(new Firma(UUID.randomUUID(), op.id(), CARLA.usuarioId(), RUT_CARLA,
                    TipoFirma.PARCIAL, null, RELOJ.instant()));
        };

        var r = firmarUna(CARLA, op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.FIRMA_DUPLICADA);
    }

    @Test
    void simuladorCaidoCortocircuitaPeroRespetaLasValidacionesLocales() {
        poderes.caido = true;
        var primera = repo.agregar(10_000_000);
        var duplicada = repo.agregar(120_000_000);
        repo.firmoAntes(duplicada, CARLA);
        var tercera = repo.agregar(10_000_000);

        var lote = casoDeUso.ejecutar(CARLA, List.of(primera.id(), UUID.randomUUID(), duplicada.id(), tercera.id()));

        assertThat(lote.resultados()).extracting(ResultadoFirmaOperacion::codigoError).containsExactly(
                CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE, CodigoRechazoFirma.OPERACION_NO_ENCONTRADA,
                CodigoRechazoFirma.FIRMA_DUPLICADA, CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
        assertThat(poderes.llamadas).isEqualTo(1);
        assertThat(estadoDe(primera)).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(estadoDe(tercera)).isEqualTo(EstadoOperacion.REGISTRADA);
    }

    @Test
    void unaFirmaDuplicadaPorCarreraInformaElEstadoActual() {
        var op = repo.agregar(120_000_000);
        repo.antesDeGuardar = () -> {
            repo.antesDeGuardar = () -> {};
            // Otra petición de Carla firmó primero: la operación ya está en FIRMA_PARCIAL (misma versión en el fake)
            repo.firmas.get(op.id()).add(new Firma(UUID.randomUUID(), op.id(), CARLA.usuarioId(), RUT_CARLA,
                    TipoFirma.PARCIAL, null, RELOJ.instant()));
            var o = repo.operaciones.get(op.id());
            repo.operaciones.put(op.id(), new Operacion(o.id(), o.numero(), o.datos(), EstadoOperacion.FIRMA_PARCIAL,
                    o.estadoCargo(), o.creadoEn(), o.actualizadoEn(), null, o.version()));
        };

        var r = firmarUna(CARLA, op);

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.FIRMA_DUPLICADA);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL);
    }

    @Test
    void unaFallaDeLaBaseEnUnaOperacionNoAfectaALasDemas() {
        var falla = new RepositorioEnMemoria() {
            UUID rota;

            @Override
            public void guardarFirma(FirmaAceptada firma, int versionLeida) {
                if (firma.operacion().id().equals(rota)) {
                    throw new IllegalStateException("statement_timeout");
                }
                super.guardarFirma(firma, versionLeida);
            }

            @Override
            public void registrarEvento(EventoHistorial evento) {
                if (evento.operacionId().equals(rota)) {
                    throw new IllegalStateException("la base sigue caída");
                }
                super.registrarEvento(evento);
            }
        };
        var primera = falla.agregar(10_000_000);
        var rota = falla.agregar(10_000_000);
        var tercera = falla.agregar(10_000_000);
        falla.rota = rota.id();

        var lote = new FirmarLoteUseCase(falla, poderes, RELOJ)
                .ejecutar(BRUNO, List.of(primera.id(), rota.id(), tercera.id()));

        assertThat(lote.resultados()).extracting(ResultadoFirmaOperacion::resultado).containsExactly(
                Resultado.FIRMA_COMPLETA, Resultado.RECHAZADA, Resultado.FIRMA_COMPLETA);
        var r = lote.resultados().get(1);
        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
        assertThat(r.numero()).isEqualTo(rota.numero());
        assertThat(r.estado()).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(falla.operaciones.get(rota.id()).estado()).isEqualTo(EstadoOperacion.REGISTRADA);
    }

    @Test
    void unaFallaAlLeerSeInformaSinNumeroYElLoteSigue() {
        var falla = new RepositorioEnMemoria() {
            UUID rota;

            @Override
            public Optional<OperacionConFirmas> buscar(UUID id, UUID empresaId) {
                if (id.equals(rota)) {
                    throw new IllegalStateException("pool agotado");
                }
                return super.buscar(id, empresaId);
            }
        };
        var rota = falla.agregar(10_000_000);
        var otra = falla.agregar(10_000_000);
        falla.rota = rota.id();

        var lote = new FirmarLoteUseCase(falla, poderes, RELOJ).ejecutar(BRUNO, List.of(rota.id(), otra.id()));

        assertThat(lote.resultados().getFirst().codigoError()).isEqualTo(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
        assertThat(lote.resultados().getFirst().numero()).isNull();
        assertThat(lote.resultados().get(1).resultado()).isEqualTo(Resultado.FIRMA_COMPLETA);
    }

    /** Reloj manual: solo avanza cuando el simulador falso "tarda". */
    static final class RelojManual extends Clock {
        java.time.Instant ahora = RELOJ.instant();

        @Override
        public ZoneId getZone() {
            return CHILE;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public java.time.Instant instant() {
            return ahora;
        }
    }

    /** El simulador tarda {@code latencia} en cada evaluación. */
    static PoderesEnMemoria simuladorLento(RelojManual reloj, java.time.Duration latencia) {
        return new PoderesEnMemoria() {
            @Override
            public EvaluacionPoderes evaluarFirma(String cuenta, long monto, Rut firmante, List<Rut> previos) {
                reloj.ahora = reloj.ahora.plus(latencia);
                return super.evaluarFirma(cuenta, monto, firmante, previos);
            }
        };
    }

    @Test
    void agotadoElPresupuestoDelLoteYaNoSeLlamaAlSimuladorNiALaBase() {
        var ops = IntStream.range(0, 10).mapToObj(i -> repo.agregar(10_000_000)).toList();
        var reloj = new RelojManual();
        var lento = simuladorLento(reloj, java.time.Duration.ofMillis(700));
        var eventosAntes = repo.eventos.size();

        // 0 → 0,7 → 1,4 → 2,1 s: la cuarta ya empieza fuera del presupuesto de 2 s
        var lote = new FirmarLoteUseCase(repo, lento, reloj, java.time.Duration.ofSeconds(2))
                .ejecutar(BRUNO, ops.stream().map(Operacion::id).toList());

        assertThat(lote.resultados()).extracting(ResultadoFirmaOperacion::resultado).containsExactly(
                Resultado.FIRMA_COMPLETA, Resultado.FIRMA_COMPLETA, Resultado.FIRMA_COMPLETA, Resultado.RECHAZADA,
                Resultado.RECHAZADA, Resultado.RECHAZADA, Resultado.RECHAZADA, Resultado.RECHAZADA,
                Resultado.RECHAZADA, Resultado.RECHAZADA);
        assertThat(lote.resultados().subList(3, 10)).allSatisfy(r -> {
            assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
            assertThat(r.numero()).isNull();
        });
        assertThat(lento.llamadas).isEqualTo(3);
        assertThat(repo.eventos.size() - eventosAntes).isEqualTo(3); // solo los 3 eventos FIRMA
        assertThat(estadoDe(ops.get(3))).isEqualTo(EstadoOperacion.REGISTRADA);
    }

    @Test
    void elReintentoPorConflictoTambienRespetaElPresupuesto() {
        var op = repo.agregar(10_000_000);
        var reloj = new RelojManual();
        var lento = simuladorLento(reloj, java.time.Duration.ofSeconds(3));
        repo.antesDeGuardar = () -> {
            repo.antesDeGuardar = () -> {};
            var o = repo.operaciones.get(op.id());
            repo.operaciones.put(op.id(), withVersion(o));
        };

        var r = new FirmarLoteUseCase(repo, lento, reloj, java.time.Duration.ofSeconds(2))
                .ejecutar(BRUNO, List.of(op.id())).resultados().getFirst();

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
        assertThat(r.numero()).isEqualTo(op.numero());
        assertThat(lento.llamadas).isEqualTo(1);
    }

    @Test
    void siFallaElHistorialSeConservaElCodigoDeNegocio() {
        var falla = new RepositorioEnMemoria() {
            @Override
            public void registrarEvento(EventoHistorial evento) {
                throw new IllegalStateException("statement_timeout");
            }
        };
        var op = falla.agregar(10_000_000);

        var r = new FirmarLoteUseCase(falla, poderes, RELOJ).ejecutar(FELIPE, List.of(op.id())).resultados()
                .getFirst();

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.SIN_PODERES);
    }

    @Test
    void unaFallaAlGuardarNoRegistraFirmaRechazadaEInformaElEstadoReleido() {
        var falla = new RepositorioEnMemoria() {
            @Override
            public void guardarFirma(FirmaAceptada firma, int versionLeida) {
                super.guardarFirma(firma, versionLeida); // el commit llegó a la base...
                throw new IllegalStateException("conexión cortada antes del ack"); // ...pero no el ack
            }
        };
        var op = falla.agregar(10_000_000);

        var r = new FirmarLoteUseCase(falla, poderes, RELOJ).ejecutar(BRUNO, List.of(op.id())).resultados()
                .getFirst();

        assertThat(r.codigoError()).isEqualTo(CodigoRechazoFirma.SERVICIO_NO_DISPONIBLE);
        assertThat(r.estado()).isEqualTo(EstadoOperacion.FIRMADA);
        assertThat(falla.eventos).extracting(EventoHistorial::evento).doesNotContain(TipoEvento.FIRMA_RECHAZADA);
    }

    @Test
    void loteDe1YDe10SonValidos() {
        var diez = IntStream.range(0, 10).mapToObj(i -> repo.agregar(1_000).id()).toList();

        assertThat(casoDeUso.ejecutar(BRUNO, diez.subList(0, 1)).total()).isEqualTo(1);
        assertThat(casoDeUso.ejecutar(CARLA, diez).total()).isEqualTo(10);
    }

    @Test
    void loteVacioDeOnceORepetidoEsInvalido() {
        var ids = IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();
        UUID uno = UUID.randomUUID();

        assertThatThrownBy(() -> casoDeUso.ejecutar(CARLA, List.of())).isInstanceOf(LoteInvalidoException.class);
        assertThatThrownBy(() -> casoDeUso.ejecutar(CARLA, ids)).isInstanceOf(LoteInvalidoException.class);
        assertThatThrownBy(() -> casoDeUso.ejecutar(CARLA, List.of(uno, uno)))
                .isInstanceOf(LoteInvalidoException.class);
        assertThatThrownBy(() -> casoDeUso.ejecutar(CARLA, null)).isInstanceOf(LoteInvalidoException.class);
    }

    @Test
    void sinFirmarOSinSerApoderadoEs403() {
        var delegadoConFirmar = new SolicitanteFirma(UUID.randomUUID(), new Rut("12345678-5"), LOS_ROBLES,
                "DELEGADO", Set.of("FIRMAR"));
        var apoderadoSinFirmar = new SolicitanteFirma(UUID.randomUUID(), RUT_CARLA, LOS_ROBLES, "APODERADO",
                Set.of("CONSULTAR"));
        var op = repo.agregar(1_000);

        assertThatThrownBy(() -> casoDeUso.ejecutar(delegadoConFirmar, List.of(op.id())))
                .isInstanceOf(SinFuncionalidadException.class);
        assertThatThrownBy(() -> casoDeUso.ejecutar(apoderadoSinFirmar, List.of(op.id())))
                .isInstanceOf(SinFuncionalidadException.class);
        assertThatThrownBy(() -> new BandejaFirmaUseCase(repo, RELOJ).ejecutar(delegadoConFirmar))
                .isInstanceOf(SinFuncionalidadException.class);
        assertThat(poderes.llamadas).isZero();
    }

    @Test
    void laBandejaPideDesdeLaPrimeraFechaFirmable() {
        var pedido = new Object[3];
        var espia = new RepositorioEnMemoria() {
            @Override
            public List<Operacion> bandejaFirma(UUID empresaId, UUID usuarioId, LocalDate desde) {
                pedido[0] = empresaId;
                pedido[1] = usuarioId;
                pedido[2] = desde;
                return List.of();
            }
        };
        Clock tarde = Clock.fixed(LocalDateTime.of(2026, 12, 15, 16, 0).atZone(CHILE).toInstant(), CHILE);

        new BandejaFirmaUseCase(espia, RELOJ).ejecutar(CARLA);
        assertThat(pedido).containsExactly(LOS_ROBLES, CARLA.usuarioId(), HOY);
        new BandejaFirmaUseCase(espia, tarde).ejecutar(CARLA);
        assertThat(pedido[2]).isEqualTo(HOY.plusDays(1));
    }
}
