package cl.bancoaustral.tav.msusuarios.application.port.out;

import cl.bancoaustral.tav.msusuarios.domain.EmpresaDelUsuario;
import cl.bancoaustral.tav.msusuarios.domain.Rut;
import cl.bancoaustral.tav.msusuarios.domain.Usuario;
import cl.bancoaustral.tav.msusuarios.domain.UsuarioDeEmpresa;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UsuarioRepositoryPort {

    Optional<Usuario> buscarPorRut(Rut rut);

    /** Relaciones activas con empresas activas, ordenadas por razón social. */
    List<EmpresaDelUsuario> empresasActivas(UUID usuarioId);

    /** Usuarios con alguna relación con la empresa, activos o no (HU-06). */
    List<UsuarioDeEmpresa> usuariosDeEmpresa(UUID empresaId);
}
