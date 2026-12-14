package cl.bancoaustral.tav.simcorecuentas.application;

import java.util.UUID;

public record ComandoCargo(UUID idOperacion, String cuenta, long monto) {}
