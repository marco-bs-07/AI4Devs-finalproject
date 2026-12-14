package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CuentaJpaRepository extends JpaRepository<CuentaJpaEntity, String> {

    List<CuentaJpaEntity> findByRutTitularOrderByNumero(String rutTitular);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from CuentaJpaEntity c where c.numero = :numero")
    Optional<CuentaJpaEntity> bloquear(@Param("numero") String numero);
}
