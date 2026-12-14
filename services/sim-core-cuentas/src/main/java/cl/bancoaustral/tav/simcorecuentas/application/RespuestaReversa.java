package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.domain.ResultadoReversa;
import java.util.UUID;

/** {@code saldoResultante} es null con NO_APLICA. */
public record RespuestaReversa(UUID idOperacion, ResultadoReversa resultado, Long saldoResultante) {}
