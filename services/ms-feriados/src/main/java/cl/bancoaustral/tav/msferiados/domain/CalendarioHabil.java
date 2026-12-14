package cl.bancoaustral.tav.msferiados.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * RN-05: un día es hábil si es de lunes a viernes y no es feriado (legal o bancario). Un feriado que cae en fin de
 * semana se informa como FERIADO, que es más informativo (spec HU-11). Regla pura: no conoce la zona horaria
 * porque trabaja con LocalDate.
 */
public final class CalendarioHabil {

    private CalendarioHabil() {
    }

    public static DiaHabil evaluar(LocalDate fecha, boolean esFeriado) {
        if (esFeriado) {
            return DiaHabil.noHabil(fecha, MotivoNoHabil.FERIADO);
        }
        DayOfWeek dia = fecha.getDayOfWeek();
        if (dia == DayOfWeek.SATURDAY || dia == DayOfWeek.SUNDAY) {
            return DiaHabil.noHabil(fecha, MotivoNoHabil.FIN_DE_SEMANA);
        }
        return DiaHabil.habil(fecha);
    }
}
