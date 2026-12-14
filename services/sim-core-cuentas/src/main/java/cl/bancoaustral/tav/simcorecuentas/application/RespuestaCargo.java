package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.domain.ResultadoCargo;
import java.util.UUID;

/** {@code saldoResultante} solo viene con OK. */
public record RespuestaCargo(UUID idOperacion, ResultadoCargo resultado, Long saldoResultante) {}
