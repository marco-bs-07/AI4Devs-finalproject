package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.AccesoDenegadoException;
import cl.bancoaustral.tav.msusuarios.domain.UsuarioDeEmpresa;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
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

    /**
     * Expone RUT y nombres de los colegas: solo para un solicitante cuya empresa activa sea {@code empresaId} y que
     * tenga CONSULTAR (también lo valida el BFF).
     */
    public List<UsuarioDeEmpresa> ejecutar(UUID empresaId, UUID empresaActiva, Set<String> funcionalidades) {
        if (empresaId == null || !empresaId.equals(empresaActiva)
                || funcionalidades == null || !funcionalidades.contains(FUNCIONALIDAD)) {
            throw new AccesoDenegadoException("Solo los usuarios con CONSULTAR en la empresa activa");
        }
        return usuarios.usuariosDeEmpresa(empresaId).stream().sorted(POR_NOMBRE).toList();
    }

    private static Comparator<UsuarioDeEmpresa> orden() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("es-CL"));
        collator.setStrength(Collator.SECONDARY);
        return Comparator.comparing(UsuarioDeEmpresa::nombre, collator).thenComparing(UsuarioDeEmpresa::id);
    }
}
