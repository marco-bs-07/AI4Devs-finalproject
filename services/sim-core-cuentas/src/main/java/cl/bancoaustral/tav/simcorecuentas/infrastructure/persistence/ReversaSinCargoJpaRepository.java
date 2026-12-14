package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReversaSinCargoJpaRepository extends JpaRepository<ReversaSinCargoJpaEntity, UUID> {
}
