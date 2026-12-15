package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.domain.EvaluacionPoderes;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import java.util.List;

/** sim-firmas-poderes: evaluación sin estado de una firma con las firmas previas (readme §2.2). */
public interface PoderesPort {

    /** @throws ServicioNoDisponibleException si el simulador no responde o responde fuera del contrato */
    EvaluacionPoderes evaluarFirma(String cuenta, long monto, Rut rutFirmante, List<Rut> firmantesPrevios);
}
