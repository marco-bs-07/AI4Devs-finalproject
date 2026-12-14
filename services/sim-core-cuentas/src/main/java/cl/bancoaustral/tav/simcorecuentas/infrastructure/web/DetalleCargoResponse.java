package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import cl.bancoaustral.tav.simcorecuentas.application.DetalleCargo;
import java.time.Instant;
import java.util.UUID;

public record DetalleCargoResponse(UUID idOperacion, String cuenta, long monto, String estado, Instant aplicadoEn,
        Instant reversadoEn) {

    static DetalleCargoResponse de(DetalleCargo d) {
        return new DetalleCargoResponse(d.idOperacion(), d.cuenta(), d.monto(), d.estado().name(), d.aplicadoEn(),
                d.reversadoEn());
    }
}
