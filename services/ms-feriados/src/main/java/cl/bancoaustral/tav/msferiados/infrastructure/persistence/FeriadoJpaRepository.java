package cl.bancoaustral.tav.msferiados.infrastructure.persistence;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface FeriadoJpaRepository extends JpaRepository<FeriadoJpaEntity, LocalDate> {

    List<FeriadoJpaEntity> findByFechaBetweenOrderByFecha(LocalDate desde, LocalDate hasta);

    @Query(value = "select distinct cast(extract(year from fecha) as integer) from feriado", nativeQuery = true)
    List<Integer> aniosCargados();
}
