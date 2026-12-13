package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.EmpresaDelUsuario;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Empresas activas del usuario, ordenadas por razón social (la primera es la empresa activa por defecto). */
public class ListarEmpresasUseCase {

    private final UsuarioRepositoryPort usuarios;

    public ListarEmpresasUseCase(UsuarioRepositoryPort usuarios) {
        this.usuarios = usuarios;
    }

    public List<EmpresaDelUsuario> ejecutar(UUID usuarioId) {
        return usuarios.empresasActivas(usuarioId).stream()
                .sorted(Comparator.comparing(EmpresaDelUsuario::razonSocial, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
