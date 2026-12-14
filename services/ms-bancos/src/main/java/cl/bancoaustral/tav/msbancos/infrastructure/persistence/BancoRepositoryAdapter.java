package cl.bancoaustral.tav.msbancos.infrastructure.persistence;

import cl.bancoaustral.tav.msbancos.application.port.out.BancoRepositoryPort;
import cl.bancoaustral.tav.msbancos.domain.Banco;
import cl.bancoaustral.tav.msbancos.domain.Servicio;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

/** Adaptador JPA con caché Caffeine; devuelve objetos de dominio inmutables. */
@Component
public class BancoRepositoryAdapter implements BancoRepositoryPort {

    public static final String CACHE_TODOS = "bancos-todos";
    public static final String CACHE_POR_CODIGO = "bancos-por-codigo";

    private final BancoJpaRepository repositorio;

    public BancoRepositoryAdapter(BancoJpaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    @Cacheable(CACHE_TODOS)
    public List<Banco> todos() {
        return repositorio.findAll().stream().map(BancoRepositoryAdapter::aDominio).toList();
    }

    @Override
    @Cacheable(CACHE_POR_CODIGO)
    public Optional<Banco> porCodigo(String codigo) {
        return repositorio.findById(codigo).map(BancoRepositoryAdapter::aDominio);
    }

    static Banco aDominio(BancoJpaEntity e) {
        Map<Servicio, Boolean> habilitaciones = new EnumMap<>(Servicio.class);
        e.getServicios().forEach(s -> habilitaciones.put(Servicio.valueOf(s.getServicio()), s.isHabilitado()));
        return new Banco(e.getCodigo(), e.getNombre(), e.getRut(), e.isVigente(), habilitaciones);
    }
}
