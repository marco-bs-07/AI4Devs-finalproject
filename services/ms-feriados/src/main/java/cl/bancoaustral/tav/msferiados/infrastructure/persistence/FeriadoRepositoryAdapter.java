package cl.bancoaustral.tav.msferiados.infrastructure.persistence;

import cl.bancoaustral.tav.msferiados.application.port.out.FeriadoRepositoryPort;
import cl.bancoaustral.tav.msferiados.domain.Feriado;
import cl.bancoaustral.tav.msferiados.domain.TipoFeriado;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/** Adaptador JPA con caché Caffeine: la clave incluye los parámetros y las colecciones son inmutables. */
@Component
public class FeriadoRepositoryAdapter implements FeriadoRepositoryPort {

    public static final String CACHE_RANGOS = "feriados-por-rango";
    public static final String CACHE_ANIOS = "feriados-anios";

    private final FeriadoJpaRepository repositorio;

    public FeriadoRepositoryAdapter(FeriadoJpaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    @Cacheable(CACHE_RANGOS)
    public List<Feriado> entre(LocalDate desde, LocalDate hasta) {
        return repositorio.findByFechaBetweenOrderByFecha(desde, hasta).stream()
                .map(e -> new Feriado(e.getFecha(), e.getDescripcion(), TipoFeriado.valueOf(e.getTipo()),
                        e.isIrrenunciable()))
                .toList();
    }

    @Override
    @Cacheable(CACHE_ANIOS)
    public Set<Integer> aniosCargados() {
        return Set.copyOf(repositorio.aniosCargados());
    }
}
