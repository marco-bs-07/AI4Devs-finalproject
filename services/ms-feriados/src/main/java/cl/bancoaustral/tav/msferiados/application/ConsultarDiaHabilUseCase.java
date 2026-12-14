package cl.bancoaustral.tav.msferiados.application;

import cl.bancoaustral.tav.msferiados.application.port.out.FeriadoRepositoryPort;
import cl.bancoaustral.tav.msferiados.domain.CalendarioHabil;
import cl.bancoaustral.tav.msferiados.domain.CalendarioNoDisponibleException;
import cl.bancoaustral.tav.msferiados.domain.DiaHabil;
import java.time.LocalDate;

/** RN-05 para una fecha concreta. */
public class ConsultarDiaHabilUseCase {

    private final FeriadoRepositoryPort feriados;

    public ConsultarDiaHabilUseCase(FeriadoRepositoryPort feriados) {
        this.feriados = feriados;
    }

    public DiaHabil ejecutar(LocalDate fecha) {
        if (!feriados.aniosCargados().contains(fecha.getYear())) {
            throw new CalendarioNoDisponibleException(fecha.getYear());
        }
        return CalendarioHabil.evaluar(fecha, !feriados.entre(fecha, fecha).isEmpty());
    }
}
