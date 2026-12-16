package cl.bancoaustral.tav.msusuarios.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UsuarioJpaRepository extends JpaRepository<UsuarioJpaEntity, UUID> {
    Optional<UsuarioJpaEntity> findByRut(String rut);

    /** HU-06: usuarios con cualquier relación (activa o no) con la empresa. */
    @Query("""
            select u from UsuarioJpaEntity u
            where u.id in (select ue.usuarioId from UsuarioEmpresaJpaEntity ue where ue.empresa.id = :empresaId)""")
    List<UsuarioJpaEntity> deEmpresa(UUID empresaId);
}
