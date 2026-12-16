package cl.bancoaustral.tav.msoperaciones.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CaducidadRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.Caducidad;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** HU-08: CaducarOperacionesUseCase con un repositorio en memoria con control de versión. */
class CaducarOperacionesUseCaseTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 15);
    static final Instant A_LAS_2330 = LocalDateTime.of(2026, 12, 15, 23, 30).atZone(CHILE).toInstant();

    /** Reloj que avanza un minuto en cada lectura: la corrida debe usar un único instante. */
    static class RelojQueAvanza extends Clock {
        Instant actual = A_LAS_2330;
        int lecturas;

        @Override public ZoneId getZone() { return CHILE; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() {
            lecturas++;
            Instant leido = actual;
            actual = actual.plus(Duration.ofMinutes(1));
            return leido;
        }
    }

    static class RepositorioEnMemoria implements CaducidadRepositoryPort {
        final Map<UUID, Operacion> operaciones = new LinkedHashMap<>();
        final List<EventoHistorial> eventos = new ArrayList<>();
        final List<UUID> guardados = new ArrayList<>();
        final Set<UUID> fallanAlBuscar = new HashSet<>();
        final Set<UUID> fallanAlGuardar = new HashSet<>();
        LocalDate hoyPedido;
        Consumer<Caducidad> antesDeGuardar = c -> {};

        Operacion agregar(EstadoOperacion estado, EstadoCargo cargo, LocalDate fecha) {
            var datos = new DatosRegistro(UUID.randomUUID(), new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                    new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                    new Monto(50_000_000), new FechaCurse(fecha), null);
            Instant creada = A_LAS_2330.minusSeconds(86_400);
            var op = new Operacion(UUID.randomUUID(), 1000L + operaciones.size(), datos, estado, cargo, creada,
                    creada, null, 2, null, null, null);
            operaciones.put(op.id(), op);
            return op;
        }

        void reemplazar(Operacion op, EstadoOperacion estado, EstadoCargo cargo) {
            operaciones.put(op.id(), new Operacion(op.id(), op.numero(), op.datos(), estado, cargo, op.creadoEn(),
                    op.actualizadoEn(), op.grupoFirmaCompleta(), op.version() + 1, null, null, null));
        }

        @Override
        public List<UUID> candidatas(LocalDate hoy) {
            hoyPedido = hoy;
            return List.copyOf(operaciones.keySet()); // el adaptador filtra; aquí se valida el filtro del dominio
        }

        @Override
        public Optional<Operacion> buscar(UUID operacionId) {
            if (fallanAlBuscar.contains(operacionId)) {
                throw new IllegalStateException("lectura fallida");
            }
            return Optional.ofNullable(operaciones.get(operacionId));
        }

        @Override
        public void guardar(Caducidad caducidad, int versionLeida) {
            UUID id = caducidad.operacion().id();
            guardados.add(id);
            antesDeGuardar.accept(caducidad);
            if (fallanAlGuardar.contains(id)) {
                throw new IllegalStateException("canceling statement due to statement timeout");
            }
            if (operaciones.get(id).version() != versionLeida) {
                throw new ConflictoDeVersionException(id);
            }
            operaciones.put(id, caducidad.operacion());
            eventos.add(caducidad.evento());
        }
    }

    final RepositorioEnMemoria repo = new RepositorioEnMemoria();
    final RelojQueAvanza reloj = new RelojQueAvanza();
    final CaducarOperacionesUseCase useCase = new CaducarOperacionesUseCase(repo, reloj);

    @Test
    void caducaLasCaducablesYOmiteLasQueNoLoSon() {
        var registrada = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        var liberada = repo.agregar(EstadoOperacion.LIBERADA, EstadoCargo.PENDIENTE, HOY);
        var futura = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.plusDays(1));

        var resultado = useCase.ejecutar();

        assertThat(resultado).isEqualTo(new ResultadoCaducidad(2, 1, 0));
        assertThat(repo.hoyPedido).isEqualTo(HOY);
        assertThat(repo.operaciones.get(registrada.id()).estado()).isEqualTo(EstadoOperacion.CADUCADA);
        assertThat(repo.operaciones.get(liberada.id()).estadoCargo()).isEqualTo(EstadoCargo.SIN_CARGO);
        assertThat(repo.operaciones.get(futura.id()).estado()).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(repo.eventos).hasSize(2);
    }

    @Test
    void sinCandidatasDevuelveCeros() {
        assertThat(useCase.ejecutar()).isEqualTo(new ResultadoCaducidad(0, 0, 0));
    }

    @Test
    void usaUnUnicoInstantePorCorridaAunqueElRelojAvance() {
        var a = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        var b = repo.agregar(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, HOY);

        useCase.ejecutar();

        assertThat(reloj.lecturas).isEqualTo(1);
        assertThat(repo.operaciones.get(a.id()).actualizadoEn()).isEqualTo(A_LAS_2330);
        assertThat(repo.operaciones.get(b.id()).actualizadoEn()).isEqualTo(A_LAS_2330);
        assertThat(repo.eventos).allSatisfy(e -> assertThat(e.ocurridoEn()).isEqualTo(A_LAS_2330));
    }

    @Test
    void conflictoYRelecturaCaducableCaducaEnElSegundoIntento() {
        var op = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        repo.antesDeGuardar = c -> {
            if (repo.guardados.size() == 1) { // una firma concurrente: queda FIRMA_PARCIAL, versión + 1
                repo.reemplazar(op, EstadoOperacion.FIRMA_PARCIAL, EstadoCargo.SIN_CARGO);
            }
        };

        assertThat(useCase.ejecutar()).isEqualTo(new ResultadoCaducidad(1, 0, 0));
        assertThat(repo.guardados).hasSize(2);
        assertThat(repo.eventos).singleElement()
                .satisfies(e -> assertThat(e.estadoAnterior()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL));
    }

    @Test
    void conflictoDosVecesQuedaOmitida() {
        var op = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        repo.antesDeGuardar = c -> repo.reemplazar(repo.operaciones.get(op.id()), EstadoOperacion.FIRMA_PARCIAL,
                EstadoCargo.SIN_CARGO);

        assertThat(useCase.ejecutar()).isEqualTo(new ResultadoCaducidad(0, 1, 0));
        assertThat(repo.guardados).hasSize(2);
        assertThat(repo.eventos).isEmpty();
    }

    @Test
    void conflictoYRelecturaNoCaducableQuedaOmitidaSinSegundoGuardado() {
        var op = repo.agregar(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, HOY);
        repo.antesDeGuardar = c -> repo.reemplazar(op, EstadoOperacion.ANULADA, EstadoCargo.SIN_CARGO);

        assertThat(useCase.ejecutar()).isEqualTo(new ResultadoCaducidad(0, 1, 0));
        assertThat(repo.guardados).hasSize(1);
        assertThat(repo.operaciones.get(op.id()).estado()).isEqualTo(EstadoOperacion.ANULADA);
    }

    @Test
    void conflictoConUnaLiberacionEnCursoQuedaOmitida() {
        var op = repo.agregar(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, HOY);
        repo.antesDeGuardar = c -> repo.reemplazar(op, EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO);

        assertThat(useCase.ejecutar()).isEqualTo(new ResultadoCaducidad(0, 1, 0));
        assertThat(repo.guardados).hasSize(1);
    }

    @Test
    void unaCandidataQueYaNoExisteQuedaOmitida() {
        var repoSinElla = new RepositorioEnMemoria() {
            @Override public List<UUID> candidatas(LocalDate hoy) { return List.of(UUID.randomUUID()); }
        };
        assertThat(new CaducarOperacionesUseCase(repoSinElla, reloj).ejecutar())
                .isEqualTo(new ResultadoCaducidad(0, 1, 0));
        assertThat(repoSinElla.guardados).isEmpty();
    }

    @Test
    void e8UnaFallaAlGuardarNoDetieneElProceso() {
        var a = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        var b = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        var c = repo.agregar(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, HOY.minusDays(1));
        repo.fallanAlGuardar.add(b.id());

        assertThat(useCase.ejecutar()).isEqualTo(new ResultadoCaducidad(2, 0, 1));
        assertThat(repo.operaciones.get(a.id()).estado()).isEqualTo(EstadoOperacion.CADUCADA);
        assertThat(repo.operaciones.get(b.id()).estado()).isEqualTo(EstadoOperacion.REGISTRADA);
        assertThat(repo.operaciones.get(c.id()).estado()).isEqualTo(EstadoOperacion.CADUCADA);
    }

    @Test
    void e8UnaFallaAlBuscarNoDetieneElProceso() {
        var a = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        var b = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY);
        repo.fallanAlBuscar.add(a.id());

        assertThat(useCase.ejecutar()).isEqualTo(new ResultadoCaducidad(1, 0, 1));
        assertThat(repo.operaciones.get(b.id()).estado()).isEqualTo(EstadoOperacion.CADUCADA);
    }

    @Test
    void e8SiFallaLaLecturaDeCandidatasLaExcepcionLlegaAlJob() {
        var repoRoto = new RepositorioEnMemoria() {
            @Override public List<UUID> candidatas(LocalDate hoy) { throw new IllegalStateException("sin base"); }
        };
        assertThatThrownBy(() -> new CaducarOperacionesUseCase(repoRoto, reloj).ejecutar())
                .isInstanceOf(IllegalStateException.class).hasMessage("sin base");
    }

    @Test
    void e5IdempotenciaLas2330RepetidasDeAbrilNoCaducanDosVeces() {
        LocalDate tres = LocalDate.of(2027, 4, 3);
        repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, tres);
        repo.agregar(EstadoOperacion.LIBERADA, EstadoCargo.PENDIENTE, tres);
        var delCuatro = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, tres.plusDays(1));
        var primera = new CaducarOperacionesUseCase(repo, Clock.fixed(Instant.parse("2027-04-04T02:30:00Z"), CHILE));
        assertThat(primera.ejecutar()).isEqualTo(new ResultadoCaducidad(2, 1, 0));

        var segunda = new CaducarOperacionesUseCase(repo, Clock.fixed(Instant.parse("2027-04-04T03:30:00Z"), CHILE));
        assertThat(segunda.ejecutar()).isEqualTo(new ResultadoCaducidad(0, 3, 0));
        assertThat(repo.hoyPedido).isEqualTo(tres);
        assertThat(repo.eventos).hasSize(2);
        assertThat(repo.operaciones.get(delCuatro.id()).estado()).isEqualTo(EstadoOperacion.REGISTRADA);
    }
}
