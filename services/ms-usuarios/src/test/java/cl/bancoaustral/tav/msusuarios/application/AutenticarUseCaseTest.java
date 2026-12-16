package cl.bancoaustral.tav.msusuarios.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msusuarios.application.port.out.PasswordHasherPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.CredencialesInvalidasException;
import cl.bancoaustral.tav.msusuarios.domain.EmpresaDelUsuario;
import cl.bancoaustral.tav.msusuarios.domain.Rut;
import cl.bancoaustral.tav.msusuarios.domain.Usuario;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AutenticarUseCaseTest {

    static final Rut ANA = Rut.de("12345678-5");
    static final Rut INACTIVO = Rut.de("13579246-2");
    static final Rut INEXISTENTE = Rut.de("11111111-1");
    static final UUID ID_ANA = UUID.randomUUID();

    /** Hasher espía: registra cada comparación; "coincide" si password == "clave:" + hash. */
    static class HasherEspia implements PasswordHasherPort {
        final List<String> hashesComparados = new ArrayList<>();

        @Override
        public boolean coincide(String password, String hash) {
            hashesComparados.add(hash);
            return password.equals("clave:" + hash);
        }
    }

    static class RepositorioEnMemoria implements UsuarioRepositoryPort {
        final Map<Rut, Usuario> usuarios = Map.of(
                ANA, new Usuario(ID_ANA, ANA, "Ana Delegada", "hash-ana", true),
                INACTIVO, new Usuario(UUID.randomUUID(), INACTIVO, "Inactivo", "hash-inactivo", false));

        @Override
        public Optional<Usuario> buscarPorRut(Rut rut) {
            return Optional.ofNullable(usuarios.get(rut));
        }

        @Override
        public List<EmpresaDelUsuario> empresasActivas(UUID usuarioId) {
            return List.of();
        }

        @Override
        public List<cl.bancoaustral.tav.msusuarios.domain.UsuarioDeEmpresa> usuariosDeEmpresa(UUID empresaId) {
            return List.of();
        }
    }

    final HasherEspia hasher = new HasherEspia();
    final AutenticarUseCase casoDeUso = new AutenticarUseCase(new RepositorioEnMemoria(), hasher);

    @Test
    void autenticaConCredencialesCorrectas() {
        var usuario = casoDeUso.ejecutar(ANA, "clave:hash-ana");

        assertThat(usuario.id()).isEqualTo(ID_ANA);
        assertThat(usuario.rut()).isEqualTo("12345678-5");
        assertThat(usuario.nombre()).isEqualTo("Ana Delegada");
        assertThat(hasher.hashesComparados).containsExactly("hash-ana");
    }

    @Test
    void claveErroneaLanzaCredencialesInvalidasTrasUnaComparacion() {
        assertThatThrownBy(() -> casoDeUso.ejecutar(ANA, "otra")).isInstanceOf(CredencialesInvalidasException.class);
        assertThat(hasher.hashesComparados).hasSize(1);
    }

    @Test
    void usuarioInexistenteCompararaContraElHashFicticio() {
        assertThatThrownBy(() -> casoDeUso.ejecutar(INEXISTENTE, "lo-que-sea"))
                .isInstanceOf(CredencialesInvalidasException.class);
        assertThat(hasher.hashesComparados).containsExactly(AutenticarUseCase.HASH_FICTICIO);
    }

    @Test
    void usuarioInactivoNoEntraNiConLaClaveCorrecta() {
        assertThatThrownBy(() -> casoDeUso.ejecutar(INACTIVO, "clave:hash-inactivo"))
                .isInstanceOf(CredencialesInvalidasException.class);
        assertThat(hasher.hashesComparados).containsExactly(AutenticarUseCase.HASH_FICTICIO);
    }
}
