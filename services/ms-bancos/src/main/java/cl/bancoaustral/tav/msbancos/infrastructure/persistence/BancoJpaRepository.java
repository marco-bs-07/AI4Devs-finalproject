package cl.bancoaustral.tav.msbancos.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface BancoJpaRepository extends JpaRepository<BancoJpaEntity, String> {
}
