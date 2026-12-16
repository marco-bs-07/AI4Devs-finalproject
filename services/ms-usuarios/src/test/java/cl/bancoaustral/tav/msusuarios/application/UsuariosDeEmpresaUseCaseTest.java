package cl.bancoaustral.tav.msusuarios.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.AccesoDenegadoException;
import cl.bancoaustral.tav.msusuarios.domain.EmpresaDelUsuario;
import cl.bancoaustral.tav.msusuarios.domain.Rut;
import cl.bancoaustral.tav.msusuarios.domain.Usuario;
import cl.bancoaustral.tav.msusuarios.domain.UsuarioDeEmpresa;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UsuariosDeEmpresaUseCaseTest {

    private final UUID empresa = UUID.randomUUID();
    private final List<UUID> consultadas = new ArrayList<>();
    private final UsuarioRepositoryPort repo = new UsuarioRepositoryPort() {
        public Optional<Usuario> buscarPorRut(Rut rut) { return Optional.empty(); }
        public List<EmpresaDelUsuario> empresasActivas(UUID id) { return List.of(); }
        public List<UsuarioDeEmpresa> usuariosDeEmpresa(UUID id) {
            consultadas.add(id);
            return List.of(new UsuarioDeEmpresa(UUID.randomUUID(), "16482937-5", "diego Apoderado"),
                    new UsuarioDeEmpresa(UUID.randomUUID(), "12345678-5", "Ana Delegada"),
                    new UsuarioDeEmpresa(UUID.randomUUID(), "15975346-8", "Ángela Apoderada"));
        }
    };
    private final UsuariosDeEmpresaUseCase casoDeUso = new UsuariosDeEmpresaUseCase(repo);

    @Test
    void usuariosDeLaEmpresaPorNombreEnEspanol() {
        var usuarios = casoDeUso.ejecutar(empresa, empresa, Set.of("CONSULTAR"));

        assertThat(consultadas).containsExactly(empresa);
        assertThat(usuarios).extracting(UsuarioDeEmpresa::nombre)
                .containsExactly("Ana Delegada", "Ángela Apoderada", "diego Apoderado");
    }

    @Test
    void rechazaOtraEmpresaQueLaActivaSinConsultarElRepositorio() {
        assertThatThrownBy(() -> casoDeUso.ejecutar(empresa, UUID.randomUUID(), Set.of("CONSULTAR")))
                .isInstanceOf(AccesoDenegadoException.class);
        assertThat(consultadas).isEmpty();
    }

    @Test
    void rechazaSinLaFuncionalidadConsultar() {
        assertThatThrownBy(() -> casoDeUso.ejecutar(empresa, empresa, Set.of("REGISTRAR", "FIRMAR")))
                .isInstanceOf(AccesoDenegadoException.class);
        assertThatThrownBy(() -> casoDeUso.ejecutar(empresa, empresa, null))
                .isInstanceOf(AccesoDenegadoException.class);
        assertThat(consultadas).isEmpty();
    }
}
