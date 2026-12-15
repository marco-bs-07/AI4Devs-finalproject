package cl.bancoaustral.tav.simfirmaspoderes.application;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.simfirmaspoderes.application.port.out.GrupoPoderRepositoryPort;
import cl.bancoaustral.tav.simfirmaspoderes.domain.Evaluacion;
import cl.bancoaustral.tav.simfirmaspoderes.domain.GrupoPoder;
import cl.bancoaustral.tav.simfirmaspoderes.domain.ResultadoEvaluacion;
import cl.bancoaustral.tav.simfirmaspoderes.domain.Rut;
import cl.bancoaustral.tav.simfirmaspoderes.domain.TipoGrupo;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** T8 de la spec HU-12b: los casos de uso con un puerto en memoria. */
class EvaluarYListarUseCaseTest {

    static final Rut BRUNO = new Rut("13579246-2");
    static final Rut ELENA = new Rut("18765432-7");

    static GrupoPoder grupo(String cuenta, String nombre, long limite, boolean vigente, Rut miembro) {
        return new GrupoPoder(UUID.randomUUID(), cuenta, "76123456-0", nombre, TipoGrupo.INDIVIDUAL, limite, vigente,
                Set.of(miembro));
    }

    /** Puerto en memoria que registra qué cuentas se consultan. */
    static class PuertoEnMemoria implements GrupoPoderRepositoryPort {
        final List<GrupoPoder> grupos;
        final List<DetalleGrupo> detalle;
        final List<String> consultas = new ArrayList<>();

        PuertoEnMemoria(List<GrupoPoder> grupos, List<DetalleGrupo> detalle) {
            this.grupos = grupos;
            this.detalle = detalle;
        }

        @Override
        public List<GrupoPoder> porCuenta(String cuenta) {
            consultas.add(cuenta);
            return grupos.stream().filter(g -> g.cuenta().equals(cuenta)).toList();
        }

        @Override
        public List<DetalleGrupo> detallePorCuenta(String cuenta) {
            consultas.add(cuenta);
            return detalle;
        }
    }

    @Test
    void evaluaSoloConLosGruposDeLaCuentaPedida() {
        var puerto = new PuertoEnMemoria(List.of(grupo("0011223344", "Gerencia General", 50_000_000, true, BRUNO)),
                List.of());
        var caso = new EvaluarFirmaUseCase(puerto);

        assertThat(caso.ejecutar(new ComandoEvaluarFirma("0022334455", 1, BRUNO, List.of())))
                .isEqualTo(Evaluacion.rechazo(ResultadoEvaluacion.SIN_PODERES));
        assertThat(caso.ejecutar(new ComandoEvaluarFirma("0011223344", 1, BRUNO, List.of())))
                .isEqualTo(new Evaluacion(ResultadoEvaluacion.FIRMA_COMPLETA, "Gerencia General"));
        assertThat(puerto.consultas).containsExactly("0022334455", "0011223344");
    }

    @Test
    void losGruposNoVigentesDeLaCuentaNoCuentan() {
        var puerto = new PuertoEnMemoria(List.of(
                grupo("0011223344", "Jefatura", 5_000_000, true, ELENA),
                grupo("0011223344", "Revocado", 500_000_000, false, ELENA)), List.of());

        assertThat(new EvaluarFirmaUseCase(puerto).ejecutar(
                        new ComandoEvaluarFirma("0011223344", 10_000_000, ELENA, List.of())))
                .isEqualTo(Evaluacion.rechazo(ResultadoEvaluacion.MONTO_EXCEDIDO));
    }

    @Test
    void listarOrdenaGruposPorLimiteYNombreYMiembrosPorNumeroDeRut() {
        var detalle = List.of(
                new DetalleGrupo("Directorio", TipoGrupo.CONJUNTO, 500_000_000, true, List.of(
                        new DetalleGrupo.Miembro("16482937-5", "Diego Apoderado"),
                        new DetalleGrupo.Miembro("15975346-8", "Carla Apoderada"),
                        new DetalleGrupo.Miembro("9876543-3", "Felipe Sinpoder"))),
                new DetalleGrupo("Zeta", TipoGrupo.INDIVIDUAL, 5_000_000, false,
                        List.of(new DetalleGrupo.Miembro("13579246-2", "Bruno Apoderado"))),
                new DetalleGrupo("Jefatura", TipoGrupo.INDIVIDUAL, 5_000_000, true,
                        List.of(new DetalleGrupo.Miembro("18765432-7", "Elena Apoderada"))));

        var r = new ListarGruposUseCase(new PuertoEnMemoria(List.of(), detalle)).ejecutar("0011223344");

        assertThat(r).extracting(DetalleGrupo::nombre).containsExactly("Jefatura", "Zeta", "Directorio");
        assertThat(r.get(2).miembros()).extracting(DetalleGrupo.Miembro::rut)
                .containsExactly("9876543-3", "15975346-8", "16482937-5");
    }
}
