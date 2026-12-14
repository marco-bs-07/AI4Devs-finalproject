package cl.bancoaustral.tav.msferiados.infrastructure.web;

import cl.bancoaustral.tav.msferiados.domain.DiaHabil;
import java.time.LocalDate;

/** motivo es null cuando el día es hábil (la clave siempre está presente). */
public record DiaHabilResponse(LocalDate fecha, boolean habil, String motivo) {
    static DiaHabilResponse de(DiaHabil d) {
        return new DiaHabilResponse(d.fecha(), d.habil(), d.motivo().map(Enum::name).orElse(null));
    }
}
