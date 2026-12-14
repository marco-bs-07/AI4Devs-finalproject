package cl.bancoaustral.tav.msferiados.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.stream.IntStream;

/** Rango inclusivo [desde, hasta] de como máximo 366 días contando ambos extremos. */
public record RangoFechas(LocalDate desde, LocalDate hasta) {

    public static final long MAXIMO_DIAS_DE_DIFERENCIA = 365;

    public RangoFechas {
        Objects.requireNonNull(desde, "desde");
        Objects.requireNonNull(hasta, "hasta");
        if (desde.isAfter(hasta)) {
            throw new RangoInvalidoException("desde es posterior a hasta");
        }
        if (ChronoUnit.DAYS.between(desde, hasta) > MAXIMO_DIAS_DE_DIFERENCIA) {
            throw new RangoInvalidoException("el rango supera 366 días");
        }
    }

    public IntStream anios() {
        return IntStream.rangeClosed(desde.getYear(), hasta.getYear());
    }
}
