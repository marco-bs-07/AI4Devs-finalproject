package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import cl.bancoaustral.tav.simcorecuentas.application.RespuestaReversa;
import java.util.UUID;

public record ReversaResponse(UUID idOperacion, String resultado, Long saldoResultante) {

    static ReversaResponse de(RespuestaReversa r) {
        return new ReversaResponse(r.idOperacion(), r.resultado().name(), r.saldoResultante());
    }
}
