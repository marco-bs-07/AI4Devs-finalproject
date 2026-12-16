package cl.bancoaustral.tav.msusuarios.infrastructure.persistence;

import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.EmpresaDelUsuario;
import cl.bancoaustral.tav.msusuarios.domain.Funcionalidad;
import cl.bancoaustral.tav.msusuarios.domain.Rut;
import cl.bancoaustral.tav.msusuarios.domain.TipoUsuario;
import cl.bancoaustral.tav.msusuarios.domain.Usuario;
import cl.bancoaustral.tav.msusuarios.domain.UsuarioDeEmpresa;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class UsuarioRepositoryAdapter implements UsuarioRepositoryPort {

    private final UsuarioJpaRepository usuarios;
    private final UsuarioEmpresaJpaRepository relaciones;

    public UsuarioRepositoryAdapter(UsuarioJpaRepository usuarios, UsuarioEmpresaJpaRepository relaciones) {
        this.usuarios = usuarios;
        this.relaciones = relaciones;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Usuario> buscarPorRut(Rut rut) {
        return usuarios.findByRut(rut.normalizado())
                .map(u -> new Usuario(u.getId(), Rut.de(u.getRut()), u.getNombre(), u.getPasswordHash(),
                        u.isActivo()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<EmpresaDelUsuario> empresasActivas(UUID usuarioId) {
        return relaciones.activasDelUsuario(usuarioId).stream()
                .map(ue -> new EmpresaDelUsuario(
                        ue.getEmpresa().getId(),
                        ue.getEmpresa().getRut(),
                        ue.getEmpresa().getRazonSocial(),
                        TipoUsuario.valueOf(ue.getTipo()),
                        ue.getFuncionalidades().stream().map(Funcionalidad::valueOf).collect(Collectors.toSet())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UsuarioDeEmpresa> usuariosDeEmpresa(UUID empresaId) {
        return usuarios.deEmpresa(empresaId).stream()
                .map(u -> new UsuarioDeEmpresa(u.getId(), u.getRut(), u.getNombre()))
                .toList();
    }
}
