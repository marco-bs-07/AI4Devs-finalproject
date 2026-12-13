package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.PasswordHasherPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.CredencialesInvalidasException;
import cl.bancoaustral.tav.msusuarios.domain.Rut;
import cl.bancoaustral.tav.msusuarios.domain.Usuario;
import cl.bancoaustral.tav.msusuarios.domain.UsuarioAutenticado;
import java.util.Optional;

/**
 * Autentica con RUT y contraseña. Siempre ejecuta exactamente una comparación bcrypt (contra un hash
 * ficticio si el usuario no existe o está inactivo) para no revelar por tiempo si el RUT existe.
 */
public class AutenticarUseCase {

    /** Hash bcrypt (coste 12) de un valor aleatorio descartado: nunca coincide. */
    static final String HASH_FICTICIO = "$2a$12$fjWtYCEiv/H9ovY0Eng1seKIv7M1C/O0kMEohv13Cx9mPUuKXR35a";

    private final UsuarioRepositoryPort usuarios;
    private final PasswordHasherPort hasher;

    public AutenticarUseCase(UsuarioRepositoryPort usuarios, PasswordHasherPort hasher) {
        this.usuarios = usuarios;
        this.hasher = hasher;
    }

    public UsuarioAutenticado ejecutar(Rut rut, String password) {
        Optional<Usuario> usuario = usuarios.buscarPorRut(rut).filter(Usuario::activo);
        String hash = usuario.map(Usuario::passwordHash).orElse(HASH_FICTICIO);
        boolean coincide = hasher.coincide(password, hash);
        if (usuario.isEmpty() || !coincide) {
            throw new CredencialesInvalidasException();
        }
        Usuario u = usuario.get();
        return new UsuarioAutenticado(u.id(), u.rut().normalizado(), u.nombre());
    }
}
