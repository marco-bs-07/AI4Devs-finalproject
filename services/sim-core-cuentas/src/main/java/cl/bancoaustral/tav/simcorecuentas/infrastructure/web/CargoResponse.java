package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import cl.bancoaustral.tav.simcorecuentas.application.RespuestaCargo;
import java.util.UUID;

public record CargoResponse(UUID idOperacion, String resultado, Long saldoResultante) {

    static CargoResponse de(RespuestaCargo r) {
        return new CargoResponse(r.idOperacion(), r.resultado().name(), r.saldoResultante());
    }
}
