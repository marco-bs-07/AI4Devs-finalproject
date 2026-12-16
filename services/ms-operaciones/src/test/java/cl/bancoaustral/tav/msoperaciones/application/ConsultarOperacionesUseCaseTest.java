package cl.bancoaustral.tav.msoperaciones.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msoperaciones.application.port.out.ConsultaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.FiltroConsulta;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** HU-06: ConsultarOperacionesUseCase con un repositorio en memoria (RN-07 y acotado a la empresa activa). */
class ConsultarOperacionesUseCaseTest {

    static final UUID LOS_ROBLES = UUID.randomUUID();
    static final UUID PACIFICO = UUID.randomUUID();
    static final SolicitanteConsulta ANA =
            new SolicitanteConsulta(UUID.randomUUID(), LOS_ROBLES, Set.of("REGISTRAR", "CONSULTAR"));
    static final SolicitanteConsulta SIN_CONSULTAR =
            new SolicitanteConsulta(UUID.randomUUID(), LOS_ROBLES, Set.of("FIRMAR"));

    final RepositorioEnMemoria repo = new RepositorioEnMemoria();
    final ConsultarOperacionesUseCase consultar = new ConsultarOperacionesUseCase(repo);

    @Test
    void listaSoloLaEmpresaActivaConElFiltroRecibido() {
        var filtro = FiltroConsulta.leer("FIRMADA", null, null, null, null);

        consultar.listar(ANA, filtro);

        assertThat(repo.empresasConsultadas).containsExactly(LOS_ROBLES);
        assertThat(repo.filtros).containsExactly(filtro);
    }

    @Test
    void sinConsultarElListadoDa403SinLeerLaBase() {
        assertThatThrownBy(() -> consultar.listar(SIN_CONSULTAR, FiltroConsulta.sinFiltros()))
                .isInstanceOf(SinFuncionalidadException.class);
        assertThat(repo.empresasConsultadas).isEmpty();
    }

    @Test
    void sinConsultarElDetalleDa403SinLeerLaBase() {
        var op = repo.agregar(LOS_ROBLES);

        assertThatThrownBy(() -> consultar.detalle(SIN_CONSULTAR, op.id()))
                .isInstanceOf(SinFuncionalidadException.class);
        assertThat(repo.empresasConsultadas).isEmpty();
    }

    @Test
    void detalleDeLaPropiaEmpresa() {
        var op = repo.agregar(LOS_ROBLES);

        assertThat(consultar.detalle(ANA, op.id()).operacion()).isEqualTo(op);
    }

    @Test
    void detalleDeOtraEmpresaEsNoEncontradaIgualQueUnaInexistente() {
        var ajena = repo.agregar(PACIFICO);

        assertThatThrownBy(() -> consultar.detalle(ANA, ajena.id()))
                .isInstanceOf(OperacionNoEncontradaException.class);
        assertThatThrownBy(() -> consultar.detalle(ANA, UUID.randomUUID()))
                .isInstanceOf(OperacionNoEncontradaException.class);
        assertThatThrownBy(() -> consultar.detalle(ANA, null))
                .isInstanceOf(OperacionNoEncontradaException.class);
    }

    @Test
    void totalDePaginas() {
        assertThat(new Pagina<>(List.of(), 0, 20, 0).totalPaginas()).isZero();
        assertThat(new Pagina<>(List.of(), 0, 20, 20).totalPaginas()).isEqualTo(1);
        assertThat(new Pagina<>(List.of(), 0, 20, 21).totalPaginas()).isEqualTo(2);
    }

    static final class RepositorioEnMemoria implements ConsultaRepositoryPort {
        final List<Operacion> operaciones = new ArrayList<>();
        final List<UUID> empresasConsultadas = new ArrayList<>();
        final List<FiltroConsulta> filtros = new ArrayList<>();

        Operacion agregar(UUID empresa) {
            var datos = new DatosRegistro(empresa, new Rut("76123456-0"), UUID.randomUUID(), "0011223344",
                    new Rut("76543210-3"), "Servicios Andes SpA", "102", "Banco Cordillera", "987654321",
                    new Monto(1_000_000), new FechaCurse(LocalDate.of(2026, 12, 15)), null);
            var ahora = Instant.parse("2026-12-15T12:00:00Z");
            var op = new Operacion(UUID.randomUUID(), 1000L + operaciones.size(), datos, EstadoOperacion.REGISTRADA,
                    EstadoCargo.SIN_CARGO, ahora, ahora, null, 0);
            operaciones.add(op);
            return op;
        }

        @Override
        public Pagina<Operacion> listar(UUID empresaId, FiltroConsulta filtro) {
            empresasConsultadas.add(empresaId);
            filtros.add(filtro);
            var propias = operaciones.stream().filter(o -> o.datos().empresaId().equals(empresaId)).toList();
            return new Pagina<>(propias, filtro.pagina(), filtro.tamano(), propias.size());
        }

        @Override
        public Optional<DetalleOperacion> detalle(UUID operacionId, UUID empresaId) {
            empresasConsultadas.add(empresaId);
            return operaciones.stream()
                    .filter(o -> o.id().equals(operacionId) && o.datos().empresaId().equals(empresaId))
                    .findFirst().map(o -> new DetalleOperacion(o, List.of(), List.of()));
        }
    }
}
