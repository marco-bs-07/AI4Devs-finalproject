package cl.bancoaustral.tav.simcorecuentas.application;

import cl.bancoaustral.tav.simcorecuentas.domain.EstadoCargo;
import java.time.Instant;
import java.util.UUID;

public record DetalleCargo(UUID idOperacion, String cuenta, long monto, EstadoCargo estado, Instant aplicadoEn,
        Instant reversadoEn) {}
