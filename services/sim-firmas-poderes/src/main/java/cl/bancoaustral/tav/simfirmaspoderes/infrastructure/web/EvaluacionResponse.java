package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import cl.bancoaustral.tav.simfirmaspoderes.domain.Evaluacion;
import cl.bancoaustral.tav.simfirmaspoderes.domain.ResultadoEvaluacion;

/** {resultado, grupo}: grupo es el nombre del grupo completado (COMPLETA) o pendiente (PARCIAL); si no, null. */
public record EvaluacionResponse(ResultadoEvaluacion resultado, String grupo) {

    static EvaluacionResponse de(Evaluacion evaluacion) {
        return new EvaluacionResponse(evaluacion.resultado(), evaluacion.grupo());
    }
}
