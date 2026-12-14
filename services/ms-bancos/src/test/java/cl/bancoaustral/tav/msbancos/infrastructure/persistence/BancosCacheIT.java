package cl.bancoaustral.tav.msbancos.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msbancos.BasePostgresIT;
import cl.bancoaustral.tav.msbancos.application.port.out.BancoRepositoryPort;
import cl.bancoaustral.tav.msbancos.domain.Banco;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;

/** T13: caché Caffeine del catálogo de bancos (consultas contadas con las estadísticas de Hibernate). */
@ActiveProfiles("local")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BancosCacheIT extends BasePostgresIT {

    @Autowired BancoRepositoryPort bancos;
    @Autowired CacheManager caches;
    @Autowired EntityManagerFactory emf;

    Statistics estadisticas;

    @BeforeEach
    void limpiar() {
        caches.getCacheNames().forEach(n -> caches.getCache(n).clear());
        estadisticas = emf.unwrap(SessionFactory.class).getStatistics();
        estadisticas.clear();
    }

    long lecturas() {
        return estadisticas.getQueryExecutionCount() + estadisticas.getEntityLoadCount();
    }

    @Test
    void elCatalogoSeLeeUnaSolaVez() {
        bancos.todos();
        long tras1 = lecturas();
        bancos.todos();

        assertThat(tras1).isPositive();
        assertThat(lecturas()).isEqualTo(tras1);
    }

    @Test
    void elDetalleSeCacheaPorCodigo() {
        bancos.porCodigo("101");
        long tras1 = lecturas();
        bancos.porCodigo("101");
        assertThat(lecturas()).isEqualTo(tras1);

        bancos.porCodigo("102");
        assertThat(lecturas()).isGreaterThan(tras1);
    }

    @Test
    void laListaCacheadaEsInmutable() {
        List<Banco> todos = bancos.todos();

        assertThatThrownBy(todos::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> todos.get(0).habilitaciones().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(bancos.todos()).hasSize(7);
    }
}
