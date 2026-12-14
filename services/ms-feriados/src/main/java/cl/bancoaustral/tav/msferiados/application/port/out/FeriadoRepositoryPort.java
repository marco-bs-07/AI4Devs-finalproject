package cl.bancoaustral.tav.msferiados.application.port.out;

import cl.bancoaustral.tav.msferiados.domain.Feriado;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

public interface FeriadoRepositoryPort {

    /** Feriados en [desde, hasta], ordenados por fecha. Lista inmutable. */
    List<Feriado> entre(LocalDate desde, LocalDate hasta);

    /** Años que tienen calendario cargado. */
    Set<Integer> aniosCargados();
}
