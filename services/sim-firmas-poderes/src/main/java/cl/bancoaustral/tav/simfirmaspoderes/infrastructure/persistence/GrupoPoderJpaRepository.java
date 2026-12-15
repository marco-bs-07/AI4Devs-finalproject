package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface GrupoPoderJpaRepository extends JpaRepository<GrupoPoderJpaEntity, UUID> {

    @Query("select distinct g from GrupoPoderJpaEntity g left join fetch g.miembros where g.cuenta = :cuenta")
    List<GrupoPoderJpaEntity> porCuentaConMiembros(@Param("cuenta") String cuenta);
}
