package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.UsuarioDeEmpresa;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Usuarios vinculados a una empresa (HU-06, decisión D2): el BFF los usa para mostrar quién hizo cada paso de una
 * operación. Incluye los usuarios y las relaciones inactivos, para que el historial no pierda los nombres. Orden
 * alfabético en español, como las empresas.
 */
public class UsuariosDeEmpresaUseCase {

    public static final String FUNCIONALIDAD = "CONSULTAR";

    private static final Comparator<UsuarioDeEmpresa> POR_NOMBRE = orden();

    private final UsuarioRepositoryPort usuarios;

    public UsuariosDeEmpresaUseCase(UsuarioRepositoryPort usuarios) {
        this.usuarios = usuarios;
    }

    public List<UsuarioDeEmpresa> ejecutar(UUID empresaId) {
        return usuarios.usuariosDeEmpresa(empresaId).stream().sorted(POR_NOMBRE).toList();
    }

    private static Comparator<UsuarioDeEmpresa> orden() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("es-CL"));
        collator.setStrength(Collator.SECONDARY);
        return Comparator.comparing(UsuarioDeEmpresa::nombre, collator).thenComparing(UsuarioDeEmpresa::id);
    }
}
