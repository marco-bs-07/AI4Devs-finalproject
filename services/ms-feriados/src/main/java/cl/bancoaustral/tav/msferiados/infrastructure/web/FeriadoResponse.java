package cl.bancoaustral.tav.msferiados.infrastructure.web;

import cl.bancoaustral.tav.msferiados.domain.Feriado;
import java.time.LocalDate;

public record FeriadoResponse(LocalDate fecha, String descripcion, String tipo, boolean irrenunciable) {
    static FeriadoResponse de(Feriado f) {
        return new FeriadoResponse(f.fecha(), f.descripcion(), f.tipo().name(), f.irrenunciable());
    }
}
