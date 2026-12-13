package cl.bancoaustral.tav.msferiados.domain;

import java.time.LocalDate;
import java.util.Objects;

/** Día no hábil por feriado legal o bancario (readme §3, feriados.feriado). */
public record Feriado(LocalDate fecha, String descripcion, TipoFeriado tipo, boolean irrenunciable) {
    public Feriado {
        Objects.requireNonNull(fecha, "fecha");
        Objects.requireNonNull(descripcion, "descripcion");
        Objects.requireNonNull(tipo, "tipo");
    }
}
