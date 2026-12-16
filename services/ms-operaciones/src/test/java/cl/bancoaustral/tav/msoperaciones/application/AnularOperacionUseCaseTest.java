package cl.bancoaustral.tav.msoperaciones.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.application.port.out.AnulacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.Anulacion;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoInvalidoException;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.TipoEvento;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** HU-07: AnularOperacionUseCase con un repositorio en memoria con control de versión. */
class AnularOperacionUseCaseTest {

    static final ZoneId CHILE = ZoneId.of("America/Santiago");
    static final LocalDate HOY = LocalDate.of(2026, 12, 16);
    static final Clock RELOJ = Clock.fixed(LocalDateTime.of(2026, 12, 16, 17, 0).atZone(CHILE).toInstant(), CHILE);
    static final UUID LOS_ROBLES = UUID.randomUUID();
    static final UUID PACIFICO = UUID.randomUUID();

    static final SolicitanteAnulacion ANA = new SolicitanteAnulacion(UUID.randomUUID(), LOS_ROBLES,
            Set.of("REGISTRAR", "ANULAR", "CONSULTAR"));
    static final SolicitanteAnulacion CARLA = new SolicitanteAnulacion(UUID.randomUUID(), LOS_ROBLES,
            Set.of("FIRMAR", "LIBERAR", "CONSULTAR"));

    static class RepositorioEnMemoria implements AnulacionRepositoryPort {
        final Map<UUID, Operacion> operaciones = new LinkedHashMap<>();
        final List<EventoHistorial> eventos = new ArrayList<>();
        final List<Integer> versionesGuardadas = new ArrayList<>();
        int lecturas;
        Consumer<Anulacion> antesDeGuardar = a -> {};

        Operacion agregar(EstadoOperacion estado, EstadoCargo cargo, LocalDate fecha, UUID empresa) {
            var datos = new DatosRegistro(empresa, new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                    new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                    new Monto(50_000_000), new FechaCurse(fecha), null);
            Instant creada = RELOJ.instant().minusSeconds(86_400);
            var op = new Operacion(UUID.randomUUID(), 1000L + operaciones.size(), datos, estado, cargo, creada,
                    creada, null, 2, null, null, null);
            operaciones.put(op.id(), op);
            return op;
        }

        Operacion registrada() {
            return agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.plusDays(2), LOS_ROBLES);
        }

        @Override
        public Optional<Operacion> buscar(UUID operacionId, UUID empresaId) {
            lecturas++;
            return Optional.ofNullable(operaciones.get(operacionId))
                    .filter(o -> o.datos().empresaId().equals(empresaId));
        }

        @Override
        public void guardar(Anulacion anulacion, int versionLeida) {
            antesDeGuardar.accept(anulacion);
            Operacion actual = operaciones.get(anulacion.operacion().id());
            if (actual.version() != versionLeida) {
                throw new ConflictoDeVersionException(actual.id());
            }
            versionesGuardadas.add(versionLeida);
            operaciones.put(actual.id(), anulacion.operacion());
            eventos.add(anulacion.evento());
        }

        /** Simula que otra transacción cambió la operación (sube la versión y, si se indica, el estado). */
        void cambiar(UUID id, EstadoOperacion estado, EstadoCargo cargo) {
            Operacion o = operaciones.get(id);
            operaciones.put(id, new Operacion(o.id(), o.numero(), o.datos(), estado, cargo, o.creadoEn(),
                    o.actualizadoEn(), o.grupoFirmaCompleta(), o.version() + 1, null, null, null));
        }
    }

    final RepositorioEnMemoria repo = new RepositorioEnMemoria();
    final AnularOperacionUseCase casoDeUso = new AnularOperacionUseCase(repo, RELOJ);

    @Test
    void anulaUnaRegistradaConElUsuarioYLaVersionLeida() {
        Operacion op = repo.registrada();

        Operacion anulada = casoDeUso.anular(ANA, op.id());

        assertThat(anulada.estado()).isEqualTo(EstadoOperacion.ANULADA);
        assertThat(anulada.actualizadoEn()).isEqualTo(RELOJ.instant());
        assertThat(repo.versionesGuardadas).containsExactly(2);
        assertThat(repo.eventos).singleElement().satisfies(e -> {
            assertThat(e.evento()).isEqualTo(TipoEvento.ANULACION);
            assertThat(e.usuarioId()).isEqualTo(ANA.usuarioId());
        });
    }

    @Test
    void rn07SinAnularResponde403SinLeer() {
        Operacion op = repo.registrada();
        assertThatThrownBy(() -> casoDeUso.anular(CARLA, op.id())).isInstanceOf(SinFuncionalidadException.class);
        assertThat(repo.lecturas).isZero();
    }

    @Test
    void d4AnulaAunqueNoLaHayaRegistrado() {
        Operacion op = repo.registrada();
        assertThat(op.datos().usuarioId()).isNotEqualTo(ANA.usuarioId());
        assertThat(casoDeUso.anular(ANA, op.id()).estado()).isEqualTo(EstadoOperacion.ANULADA);
    }

    @Test
    void inexistenteUOtraEmpresaEsNoEncontrada() {
        Operacion dePacifico = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY, PACIFICO);
        assertThatThrownBy(() -> casoDeUso.anular(ANA, dePacifico.id()))
                .isInstanceOf(OperacionNoEncontradaException.class);
        assertThatThrownBy(() -> casoDeUso.anular(ANA, UUID.randomUUID()))
                .isInstanceOf(OperacionNoEncontradaException.class);
        assertThat(repo.versionesGuardadas).isEmpty();
    }

    @Test
    void estadoNoAnulableEsEstadoInvalidoSinGuardar() {
        Operacion op = repo.agregar(EstadoOperacion.LIBERADA, EstadoCargo.APLICADO, HOY, LOS_ROBLES);
        assertThatThrownBy(() -> casoDeUso.anular(ANA, op.id()))
                .isInstanceOf(EstadoInvalidoException.class)
                .hasMessage("La operación está Liberada y no se puede anular")
                .satisfies(e -> assertThat(((EstadoInvalidoException) e).codigo()).isEqualTo("ESTADO_INVALIDO"));
        assertThat(repo.versionesGuardadas).isEmpty();
    }

    @Test
    void cargoEnCursoYFechaVencidaSonEstadoInvalido() {
        Operacion enProceso = repo.agregar(EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO, HOY, LOS_ROBLES);
        Operacion vencida = repo.agregar(EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, HOY.minusDays(1),
                LOS_ROBLES);
        assertThatThrownBy(() -> casoDeUso.anular(ANA, enProceso.id()))
                .isInstanceOf(EstadoInvalidoException.class).hasMessage("La operación tiene un cargo en curso");
        assertThatThrownBy(() -> casoDeUso.anular(ANA, vencida.id()))
                .isInstanceOf(EstadoInvalidoException.class).hasMessage("La fecha de curse ya pasó");
    }

    @Test
    void s1ConflictoYSigueAnulableSeAnulaConLaVersionNueva() {
        Operacion op = repo.registrada();
        repo.antesDeGuardar = a -> {
            repo.antesDeGuardar = x -> {};
            repo.cambiar(op.id(), EstadoOperacion.FIRMA_PARCIAL, EstadoCargo.SIN_CARGO); // una firma concurrente
        };

        Operacion anulada = casoDeUso.anular(ANA, op.id());

        assertThat(anulada.estado()).isEqualTo(EstadoOperacion.ANULADA);
        assertThat(repo.lecturas).isEqualTo(2);
        assertThat(repo.versionesGuardadas).containsExactly(3);
        assertThat(repo.eventos).singleElement()
                .satisfies(e -> assertThat(e.estadoAnterior()).isEqualTo(EstadoOperacion.FIRMA_PARCIAL));
    }

    @Test
    void s1ConflictoYYaNoEsAnulableEsEstadoInvalido() {
        Operacion op = repo.agregar(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, HOY, LOS_ROBLES);
        repo.antesDeGuardar = a -> {
            repo.antesDeGuardar = x -> {};
            repo.cambiar(op.id(), EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO); // una liberación concurrente
        };

        assertThatThrownBy(() -> casoDeUso.anular(ANA, op.id()))
                .isInstanceOf(EstadoInvalidoException.class).hasMessage("La operación tiene un cargo en curso");
        assertThat(repo.eventos).isEmpty();
    }

    @Test
    void s1DosConflictosSeguidosEsEstadoInvalidoSinTercerIntento() {
        Operacion op = repo.registrada();
        repo.antesDeGuardar = a -> repo.cambiar(op.id(), EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO);

        assertThatThrownBy(() -> casoDeUso.anular(ANA, op.id()))
                .isInstanceOf(EstadoInvalidoException.class)
                .hasMessage("La operación cambió; actualice el detalle");
        assertThat(repo.lecturas).isEqualTo(2);
        assertThat(repo.eventos).isEmpty();
    }
}
