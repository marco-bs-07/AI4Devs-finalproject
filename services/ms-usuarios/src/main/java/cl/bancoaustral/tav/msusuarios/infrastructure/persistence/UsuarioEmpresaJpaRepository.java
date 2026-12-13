package cl.bancoaustral.tav.msusuarios.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UsuarioEmpresaJpaRepository extends JpaRepository<UsuarioEmpresaJpaEntity, UUID> {

    @Query("""
            select ue from UsuarioEmpresaJpaEntity ue join fetch ue.empresa e
            where ue.usuarioId = :usuarioId and ue.activo = true and e.activa = true
            order by e.razonSocial""")
    List<UsuarioEmpresaJpaEntity> activasDelUsuario(UUID usuarioId);
}
