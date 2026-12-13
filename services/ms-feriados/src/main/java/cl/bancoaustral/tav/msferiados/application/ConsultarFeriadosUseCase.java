package cl.bancoaustral.tav.msferiados.application;

import cl.bancoaustral.tav.msferiados.application.port.out.FeriadoRepositoryPort;
import cl.bancoaustral.tav.msferiados.domain.CalendarioNoDisponibleException;
import cl.bancoaustral.tav.msferiados.domain.Feriado;
import cl.bancoaustral.tav.msferiados.domain.RangoFechas;
import java.util.List;
import java.util.Set;

/** Feriados de un rango. Todo o nada: si algún año del rango no tiene calendario, falla (spec HU-11). */
public class ConsultarFeriadosUseCase {

    private final FeriadoRepositoryPort feriados;

    public ConsultarFeriadosUseCase(FeriadoRepositoryPort feriados) {
        this.feriados = feriados;
    }

    public List<Feriado> ejecutar(RangoFechas rango) {
        Set<Integer> cargados = feriados.aniosCargados();
        rango.anios().filter(anio -> !cargados.contains(anio)).findFirst().ifPresent(anio -> {
            throw new CalendarioNoDisponibleException(anio);
        });
        return feriados.entre(rango.desde(), rango.hasta());
    }
}
