package cl.bancoaustral.tav.simfirmaspoderes.domain;

import static cl.bancoaustral.tav.simfirmaspoderes.domain.ResultadoEvaluacion.FIRMA_COMPLETA;
import static cl.bancoaustral.tav.simfirmaspoderes.domain.ResultadoEvaluacion.FIRMA_PARCIAL;
import static cl.bancoaustral.tav.simfirmaspoderes.domain.ResultadoEvaluacion.MONTO_EXCEDIDO;
import static cl.bancoaustral.tav.simfirmaspoderes.domain.ResultadoEvaluacion.SIN_PODERES;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * T3 a T7 de la spec HU-12b: todas las ramas del algoritmo del readme §2.2 con los grupos del Gherkin de HU-04
 * (cuenta 0011223344).
 */
class EvaluadorFirmaTest {

    static final Rut BRUNO = new Rut("13579246-2");
    static final Rut CARLA = new Rut("15975346-8");
    static final Rut DIEGO = new Rut("16482937-5");
    static final Rut ELENA = new Rut("18765432-7");
    static final Rut FELIPE = new Rut("9876543-3");

    static final GrupoPoder GERENCIA = grupo("Gerencia General", TipoGrupo.INDIVIDUAL, 50_000_000, true, BRUNO);
    static final GrupoPoder DIRECTORIO = grupo("Directorio", TipoGrupo.CONJUNTO, 500_000_000, true, CARLA, DIEGO);
    static final GrupoPoder JEFATURA = grupo("Jefatura", TipoGrupo.INDIVIDUAL, 5_000_000, true, ELENA);
    static final List<GrupoPoder> SEMILLA = List.of(GERENCIA, DIRECTORIO, JEFATURA);

    static GrupoPoder grupo(String nombre, TipoGrupo tipo, long limite, boolean vigente, Rut... miembros) {
        return new GrupoPoder(
                UUID.randomUUID(), "0011223344", "76123456-0", nombre, tipo, limite, vigente, Set.of(miembros));
    }

    static Evaluacion evaluar(List<GrupoPoder> grupos, long monto, Rut firmante, Rut... previos) {
        return EvaluadorFirma.evaluar(grupos, monto, firmante, List.of(previos));
    }

    // --- RN-09: sin poderes

    @Test
    void felipeSinGrupoEsSinPoderes() {
        assertThat(evaluar(SEMILLA, 10_000_000, FELIPE)).isEqualTo(Evaluacion.rechazo(SIN_PODERES));
    }

    @Test
    void cuentaSinGruposEsSinPoderes() {
        assertThat(evaluar(List.of(), 1, BRUNO)).isEqualTo(Evaluacion.rechazo(SIN_PODERES));
    }

    @Test
    void firmanteSoloEnGrupoNoVigenteEsSinPoderes() {
        var revocado = grupo("Revocado", TipoGrupo.INDIVIDUAL, 500_000_000, false, FELIPE);
        assertThat(evaluar(List.of(GERENCIA, revocado), 1, FELIPE)).isEqualTo(Evaluacion.rechazo(SIN_PODERES));
    }

    // --- RN-10: monto excedido

    @Test
    void elenaFirmaDiezMillonesConLimiteDeCincoEsMontoExcedido() {
        assertThat(evaluar(SEMILLA, 10_000_000, ELENA)).isEqualTo(Evaluacion.rechazo(MONTO_EXCEDIDO));
    }

    @Test
    void brunoUnPesoSobreElLimiteEsMontoExcedido() {
        assertThat(evaluar(SEMILLA, 50_000_001, BRUNO)).isEqualTo(Evaluacion.rechazo(MONTO_EXCEDIDO));
    }

    @Test
    void carlaOchocientosMillonesEsMontoExcedido() {
        assertThat(evaluar(SEMILLA, 800_000_000, CARLA)).isEqualTo(Evaluacion.rechazo(MONTO_EXCEDIDO));
    }

    @Test
    void grupoNoVigenteQueCubreNoEvitaElMontoExcedido() {
        var revocado = grupo("Revocado", TipoGrupo.INDIVIDUAL, 500_000_000, false, ELENA);
        assertThat(evaluar(List.of(JEFATURA, revocado), 10_000_000, ELENA))
                .isEqualTo(Evaluacion.rechazo(MONTO_EXCEDIDO));
    }

    // --- RN-12: mejor combinación

    @Test
    void brunoDiezMillonesCompletaGerenciaGeneral() {
        assertThat(evaluar(SEMILLA, 10_000_000, BRUNO)).isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Gerencia General"));
    }

    @Test
    void brunoEnElLimiteExactoCompleta() {
        assertThat(evaluar(SEMILLA, 50_000_000, BRUNO)).isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Gerencia General"));
    }

    @Test
    void montoMinimoDeUnPesoCompleta() {
        assertThat(evaluar(SEMILLA, 1, BRUNO).resultado()).isEqualTo(FIRMA_COMPLETA);
    }

    @Test
    void carlaCientoVeinteMillonesQuedaParcialConDirectorioPendiente() {
        assertThat(evaluar(SEMILLA, 120_000_000, CARLA)).isEqualTo(new Evaluacion(FIRMA_PARCIAL, "Directorio"));
    }

    @Test
    void diegoConCarlaPreviaCompletaDirectorio() {
        assertThat(evaluar(SEMILLA, 120_000_000, DIEGO, CARLA)).isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Directorio"));
    }

    @Test
    void loteMixtoDeHu04VistoDesdeElSimulador() {
        assertThat(evaluar(SEMILLA, 40_000_000, CARLA, DIEGO)).isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Directorio"));
        assertThat(evaluar(SEMILLA, 120_000_000, CARLA)).isEqualTo(new Evaluacion(FIRMA_PARCIAL, "Directorio"));
        assertThat(evaluar(SEMILLA, 800_000_000, CARLA)).isEqualTo(Evaluacion.rechazo(MONTO_EXCEDIDO));
    }

    @Test
    void parcialConDosGruposPendientesInformaElDeMenorLimite() {
        var comite = grupo("Comité", TipoGrupo.CONJUNTO, 100_000_000, true, CARLA, BRUNO);
        assertThat(evaluar(List.of(DIRECTORIO, comite), 60_000_000, CARLA))
                .isEqualTo(new Evaluacion(FIRMA_PARCIAL, "Comité"));
    }

    @Test
    void parcialSoloInformaGruposDelFirmanteQueCubrenElMonto() {
        // Carla está en Pequeño (no cubre) y en Directorio (cubre, pendiente) → informa Directorio.
        var pequeno = grupo("Pequeño", TipoGrupo.CONJUNTO, 1_000_000, true, CARLA, BRUNO);
        assertThat(evaluar(List.of(DIRECTORIO, pequeno), 10_000_000, CARLA))
                .isEqualTo(new Evaluacion(FIRMA_PARCIAL, "Directorio"));
    }

    // --- Desempate

    @Test
    void variosCompletosGanaElDeMenorLimite() {
        assertThat(evaluar(SEMILLA, 10_000_000, DIEGO, CARLA, BRUNO))
                .isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Gerencia General"));
    }

    @Test
    void desempateEntreIndividualesConLaSemilla() {
        assertThat(evaluar(SEMILLA, 1_000_000, BRUNO, ELENA)).isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Jefatura"));
    }

    @Test
    void empateDeLimiteSeResuelvePorNombre() {
        var beta = grupo("Beta", TipoGrupo.INDIVIDUAL, 10_000_000, true, BRUNO);
        var alfa = grupo("Alfa", TipoGrupo.INDIVIDUAL, 10_000_000, true, BRUNO);
        assertThat(evaluar(List.of(beta, alfa), 1, BRUNO)).isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Alfa"));
        assertThat(evaluar(List.of(alfa, beta), 1, BRUNO)).isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Alfa"));
    }

    // --- Casos límite

    @Test
    void previosQueNoSonMiembrosSeIgnoran() {
        assertThat(evaluar(SEMILLA, 120_000_000, CARLA, FELIPE, BRUNO))
                .isEqualTo(new Evaluacion(FIRMA_PARCIAL, "Directorio"));
    }

    @Test
    void firmanteRepetidoEnPreviosNoCambiaElResultado() {
        assertThat(evaluar(SEMILLA, 120_000_000, CARLA, CARLA, CARLA))
                .isEqualTo(new Evaluacion(FIRMA_PARCIAL, "Directorio"));
    }

    @Test
    void grupoNoVigenteNoCompletaAunqueSusMiembrosHayanFirmado() {
        var revocado = grupo("Revocado", TipoGrupo.INDIVIDUAL, 500_000_000, false, BRUNO);
        assertThat(evaluar(List.of(DIRECTORIO, revocado), 120_000_000, CARLA, BRUNO))
                .isEqualTo(new Evaluacion(FIRMA_PARCIAL, "Directorio"));
    }

    @Test
    void firmanteConUnGrupoQueCubreYOtroQueNoEvaluaConElQueCubre() {
        var chico = grupo("Chico", TipoGrupo.INDIVIDUAL, 1_000_000, true, DIEGO);
        assertThat(evaluar(List.of(DIRECTORIO, chico), 120_000_000, DIEGO, CARLA))
                .isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Directorio"));
    }

    /** Supuesto de la spec: lo dice el algoritmo; ms-operaciones rechaza por estado una operación ya FIRMADA. */
    @Test
    void completaPorPreviosSinAporteDelFirmante() {
        assertThat(evaluar(SEMILLA, 10_000_000, CARLA, BRUNO))
                .isEqualTo(new Evaluacion(FIRMA_COMPLETA, "Gerencia General"));
    }

    @Test
    void noModificaLasColeccionesRecibidas() {
        var grupos = new ArrayList<>(SEMILLA);
        var previos = new ArrayList<>(List.of(CARLA));
        EvaluadorFirma.evaluar(grupos, 120_000_000, DIEGO, previos);
        assertThat(grupos).containsExactlyElementsOf(SEMILLA);
        assertThat(previos).containsExactly(CARLA);
    }
}
