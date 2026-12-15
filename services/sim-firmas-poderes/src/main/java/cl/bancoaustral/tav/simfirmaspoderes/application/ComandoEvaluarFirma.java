package cl.bancoaustral.tav.simfirmaspoderes.application;

import cl.bancoaustral.tav.simfirmaspoderes.domain.Rut;
import java.util.List;

public record ComandoEvaluarFirma(String cuenta, long monto, Rut firmante, List<Rut> firmantesPrevios) {

    public ComandoEvaluarFirma {
        firmantesPrevios = List.copyOf(firmantesPrevios);
    }
}
