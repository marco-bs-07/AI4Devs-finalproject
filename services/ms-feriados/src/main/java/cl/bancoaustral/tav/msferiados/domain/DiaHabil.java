package cl.bancoaustral.tav.msferiados.domain;

import java.time.LocalDate;
import java.util.Optional;

/** Resultado de evaluar RN-05 para una fecha. */
public record DiaHabil(LocalDate fecha, boolean habil, Optional<MotivoNoHabil> motivo) {

    public static DiaHabil habil(LocalDate fecha) {
        return new DiaHabil(fecha, true, Optional.empty());
    }

    public static DiaHabil noHabil(LocalDate fecha, MotivoNoHabil motivo) {
        return new DiaHabil(fecha, false, Optional.of(motivo));
    }
}
