package cl.bancoaustral.tav.msusuarios.application;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.EmpresaDelUsuario;
import cl.bancoaustral.tav.msusuarios.domain.Funcionalidad;
import cl.bancoaustral.tav.msusuarios.domain.Rut;
import cl.bancoaustral.tav.msusuarios.domain.TipoUsuario;
import cl.bancoaustral.tav.msusuarios.domain.Usuario;
import cl.bancoaustral.tav.msusuarios.domain.UsuarioDeEmpresa;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ListarEmpresasUseCaseTest {

    static EmpresaDelUsuario empresa(String razonSocial) {
        return new EmpresaDelUsuario(UUID.randomUUID(), "1-9", razonSocial, TipoUsuario.DELEGADO,
                Set.of(Funcionalidad.CONSULTAR));
    }

    @Test
    void ordenaPorRazonSocialEnEspanolSinImportarMayusculasNiTildes() {
        UsuarioRepositoryPort repo = new UsuarioRepositoryPort() {
            public Optional<Usuario> buscarPorRut(Rut rut) { return Optional.empty(); }
            public List<EmpresaDelUsuario> empresasActivas(UUID id) {
                return List.of(empresa("Inversiones Los Robles SpA"), empresa("comercial Pacífico Ltda."),
                        empresa("Banco Sur SA"), empresa("Árbol SpA"));
            }
            public List<UsuarioDeEmpresa> usuariosDeEmpresa(UUID id) { return List.of(); }
        };

        var empresas = new ListarEmpresasUseCase(repo).ejecutar(UUID.randomUUID());

        assertThat(empresas).extracting(EmpresaDelUsuario::razonSocial)
                .containsExactly("Árbol SpA", "Banco Sur SA", "comercial Pacífico Ltda.",
                        "Inversiones Los Robles SpA");
    }

    @Test
    void usuariosDeLaEmpresaPorNombreEnEspanol() {
        UUID empresa = UUID.randomUUID();
        List<UUID> consultadas = new java.util.ArrayList<>();
        UsuarioRepositoryPort repo = new UsuarioRepositoryPort() {
            public Optional<Usuario> buscarPorRut(Rut rut) { return Optional.empty(); }
            public List<EmpresaDelUsuario> empresasActivas(UUID id) { return List.of(); }
            public List<UsuarioDeEmpresa> usuariosDeEmpresa(UUID id) {
                consultadas.add(id);
                return List.of(new UsuarioDeEmpresa(UUID.randomUUID(), "16482937-5", "diego Apoderado"),
                        new UsuarioDeEmpresa(UUID.randomUUID(), "12345678-5", "Ana Delegada"),
                        new UsuarioDeEmpresa(UUID.randomUUID(), "15975346-8", "Ángela Apoderada"));
            }
        };

        var usuarios = new UsuariosDeEmpresaUseCase(repo).ejecutar(empresa);

        assertThat(consultadas).containsExactly(empresa);
        assertThat(usuarios).extracting(UsuarioDeEmpresa::nombre)
                .containsExactly("Ana Delegada", "Ángela Apoderada", "diego Apoderado");
    }
}
