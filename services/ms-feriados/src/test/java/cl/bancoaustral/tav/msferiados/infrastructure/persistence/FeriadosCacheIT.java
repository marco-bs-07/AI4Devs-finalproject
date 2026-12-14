package cl.bancoaustral.tav.msferiados.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msferiados.BasePostgresIT;
import cl.bancoaustral.tav.msferiados.application.ConsultarDiaHabilUseCase;
import cl.bancoaustral.tav.msferiados.application.port.out.FeriadoRepositoryPort;
import cl.bancoaustral.tav.msferiados.domain.CalendarioNoDisponibleException;
import cl.bancoaustral.tav.msferiados.domain.Feriado;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDate;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;

/** T13: caché Caffeine. Cuenta las consultas reales con las estadísticas de Hibernate (sin Thread.sleep). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FeriadosCacheIT extends BasePostgresIT {

    static final LocalDate DESDE = LocalDate.of(2026, 9, 1);
    static final LocalDate HASTA = LocalDate.of(2026, 9, 30);

    @Autowired FeriadoRepositoryPort feriados;
    @Autowired CacheManager caches;
    @Autowired EntityManagerFactory emf;

    Statistics estadisticas;

    @BeforeEach
    void limpiar() {
        caches.getCacheNames().forEach(n -> caches.getCache(n).clear());
        estadisticas = emf.unwrap(SessionFactory.class).getStatistics();
        estadisticas.clear();
    }

    @Test
    void laSegundaConsultaIgualNoVaALaBaseDeDatos() {
        feriados.entre(DESDE, HASTA);
        long tras1 = estadisticas.getQueryExecutionCount();
        feriados.entre(DESDE, HASTA);

        assertThat(tras1).isEqualTo(1);
        assertThat(estadisticas.getQueryExecutionCount()).isEqualTo(1);
    }

    @Test
    void laClaveIncluyeLosParametros() {
        List<Feriado> septiembre = feriados.entre(DESDE, HASTA);
        List<Feriado> diciembre = feriados.entre(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31));

        assertThat(estadisticas.getQueryExecutionCount()).isEqualTo(2);
        assertThat(septiembre).isNotEqualTo(diciembre);
    }

    @Test
    void lasColeccionesCacheadasSonInmutables() {
        List<Feriado> lista = feriados.entre(DESDE, HASTA);

        assertThatThrownBy(lista::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> feriados.aniosCargados().add(2030)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(feriados.entre(DESDE, HASTA)).hasSize(3);
    }

    @Autowired ConsultarDiaHabilUseCase consultarDiaHabil;

    @Test
    void unaConsultaFueraDelCalendarioNoContaminaLaCache() {
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> consultarDiaHabil.ejecutar(LocalDate.of(2028, 1, 3)))
                    .isInstanceOf(CalendarioNoDisponibleException.class);
        }
        assertThat(feriados.aniosCargados()).containsExactlyInAnyOrder(2026, 2027);
        assertThat(caches.getCache(FeriadoRepositoryAdapter.CACHE_RANGOS).get(
                new org.springframework.cache.interceptor.SimpleKey(LocalDate.of(2028, 1, 3), LocalDate.of(2028, 1, 3))))
                .isNull();
    }

    @Test
    void losAniosCargadosSonDosMilVeintiseisYVeintisiete() {
        assertThat(feriados.aniosCargados()).containsExactlyInAnyOrder(2026, 2027);
    }
}
