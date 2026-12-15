package cl.bancoaustral.tav.simfirmaspoderes.domain;

import java.util.Objects;

/**
 * Resultado de la evaluación y nombre del grupo: con FIRMA_COMPLETA, el que completó la firma; con FIRMA_PARCIAL,
 * el grupo pendiente del firmante (spec HU-12b, decisión 3); null en los rechazos.
 */
public record Evaluacion(ResultadoEvaluacion resultado, String grupo) {

    public Evaluacion {
        Objects.requireNonNull(resultado, "resultado");
        boolean conGrupo =
                resultado == ResultadoEvaluacion.FIRMA_COMPLETA || resultado == ResultadoEvaluacion.FIRMA_PARCIAL;
        if (conGrupo != (grupo != null)) {
            throw new IllegalArgumentException("El grupo solo se informa con FIRMA_COMPLETA o FIRMA_PARCIAL");
        }
    }

    public static Evaluacion rechazo(ResultadoEvaluacion resultado) {
        return new Evaluacion(resultado, null);
    }
}
