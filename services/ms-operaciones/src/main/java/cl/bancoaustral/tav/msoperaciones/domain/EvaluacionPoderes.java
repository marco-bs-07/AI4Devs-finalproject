package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;

/**
 * Evaluación de sim-firmas-poderes: el grupo que completó la firma (COMPLETA), el grupo pendiente del firmante
 * (PARCIAL) o nulo en los rechazos.
 */
public record EvaluacionPoderes(ResultadoEvaluacion resultado, String grupo) {

    public EvaluacionPoderes {
        Objects.requireNonNull(resultado, "resultado");
        if (resultado.aceptada() && (grupo == null || grupo.isBlank())) {
            throw new IllegalArgumentException("Una firma aceptada debe indicar el grupo");
        }
        if (!resultado.aceptada()) {
            grupo = null;
        }
    }
}
