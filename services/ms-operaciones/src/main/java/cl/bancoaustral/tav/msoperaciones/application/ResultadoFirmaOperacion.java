package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.CodigoRechazoFirma;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import java.util.UUID;

/**
 * Resultado de una operación del lote (readme §4, LoteFirmaResponse). En un rechazo, número y estado son los
 * actuales (nulos si la operación no se encontró).
 */
public record ResultadoFirmaOperacion(UUID operacionId, Long numero, Resultado resultado, EstadoOperacion estado,
        String grupo, CodigoRechazoFirma codigoError, String mensaje) {

    public enum Resultado { FIRMA_COMPLETA, FIRMA_PARCIAL, RECHAZADA }

    public boolean exitosa() {
        return resultado != Resultado.RECHAZADA;
    }
}
