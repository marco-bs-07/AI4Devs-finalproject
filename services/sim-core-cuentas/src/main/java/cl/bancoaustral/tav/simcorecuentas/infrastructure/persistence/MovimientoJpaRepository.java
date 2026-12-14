package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MovimientoJpaRepository extends JpaRepository<MovimientoJpaEntity, UUID> {

    List<MovimientoJpaEntity> findByIdOperacionOrderByCreadoEn(UUID idOperacion);
}
