package cl.bancoaustral.tav.simfirmaspoderes.application;

import cl.bancoaustral.tav.simfirmaspoderes.application.port.out.GrupoPoderRepositoryPort;
import cl.bancoaustral.tav.simfirmaspoderes.domain.Evaluacion;
import cl.bancoaustral.tav.simfirmaspoderes.domain.EvaluadorFirma;

/**
 * POST /poderes/evaluar-firma: evaluación sin estado (readme §2.2). No guarda nada; la duplicidad de firmas (RN-11)
 * y el estado de la operación los controla ms-operaciones.
 */
public class EvaluarFirmaUseCase {

    private final GrupoPoderRepositoryPort grupos;

    public EvaluarFirmaUseCase(GrupoPoderRepositoryPort grupos) {
        this.grupos = grupos;
    }

    public Evaluacion ejecutar(ComandoEvaluarFirma comando) {
        return EvaluadorFirma.evaluar(
                grupos.porCuenta(comando.cuenta()), comando.monto(), comando.firmante(), comando.firmantesPrevios());
    }
}
