package cl.bancoaustral.tav.simfirmaspoderes.domain;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Algoritmo de evaluación de firma del readme §2.2, sin estado:
 *
 * <pre>
 * G  = grupos vigentes de la cuenta
 * Gf = { g ∈ G | rutFirmante ∈ miembros(g) }
 * si Gf = ∅                              → SIN_PODERES
 * si ∀ g ∈ Gf: limite(g) &lt; monto         → MONTO_EXCEDIDO
 * F  = firmantesPrevios ∪ { rutFirmante }
 * completos = { g ∈ G | limite(g) ≥ monto ∧ completo(g, F) }
 * si completos ≠ ∅ → FIRMA_COMPLETA (grupo = el de menor límite que cubra el monto)
 * si no            → FIRMA_PARCIAL  (grupo = el pendiente del firmante que cubre el monto, spec HU-12b decisión 3)
 * </pre>
 *
 * Desempate (no lo fija el readme): menor límite y, si empatan, el primero por nombre.
 */
public final class EvaluadorFirma {

    static final Comparator<GrupoPoder> PRIORIDAD =
            Comparator.comparingLong(GrupoPoder::montoLimite).thenComparing(GrupoPoder::nombre);

    private EvaluadorFirma() {}

    /**
     * @param grupos grupos de la cuenta; los no vigentes se ignoran
     */
    public static Evaluacion evaluar(
            Collection<GrupoPoder> grupos, long monto, Rut firmante, Collection<Rut> firmantesPrevios) {
        Objects.requireNonNull(firmante, "firmante");
        List<GrupoPoder> vigentes = grupos.stream().filter(GrupoPoder::vigente).toList();

        List<GrupoPoder> delFirmante = vigentes.stream().filter(g -> g.incluye(firmante)).toList();
        if (delFirmante.isEmpty()) {
            return Evaluacion.rechazo(ResultadoEvaluacion.SIN_PODERES);
        }
        List<GrupoPoder> delFirmanteQueCubren =
                delFirmante.stream().filter(g -> g.cubre(monto)).toList();
        if (delFirmanteQueCubren.isEmpty()) {
            return Evaluacion.rechazo(ResultadoEvaluacion.MONTO_EXCEDIDO);
        }

        var firmantes = new HashSet<Rut>(firmantesPrevios);
        firmantes.add(firmante);
        return vigentes.stream()
                .filter(g -> g.cubre(monto) && g.completoCon(firmantes))
                .min(PRIORIDAD)
                .map(g -> new Evaluacion(ResultadoEvaluacion.FIRMA_COMPLETA, g.nombre()))
                .orElseGet(() -> new Evaluacion(
                        ResultadoEvaluacion.FIRMA_PARCIAL,
                        delFirmanteQueCubren.stream().min(PRIORIDAD).orElseThrow().nombre()));
    }
}
