package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.UsuarioRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.EmpresaDelUsuario;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Empresas activas del usuario, ordenadas por razón social (la primera es la empresa activa por defecto).
 * El orden es alfabético en español (es-CL): sin distinguir mayúsculas ni tildes ("Árbol" va antes que "Banco").
 * Esta es la única regla de orden: no depende de la collation de la base de datos.
 */
public class ListarEmpresasUseCase {

    private static final Comparator<EmpresaDelUsuario> POR_RAZON_SOCIAL = orden();

    private final UsuarioRepositoryPort usuarios;

    public ListarEmpresasUseCase(UsuarioRepositoryPort usuarios) {
        this.usuarios = usuarios;
    }

    public List<EmpresaDelUsuario> ejecutar(UUID usuarioId) {
        return usuarios.empresasActivas(usuarioId).stream()
                .sorted(POR_RAZON_SOCIAL)
                .toList();
    }

    private static Comparator<EmpresaDelUsuario> orden() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("es-CL"));
        collator.setStrength(Collator.SECONDARY); // ignora mayúsculas; las tildes solo desempatan
        return Comparator.comparing(EmpresaDelUsuario::razonSocial, collator)
                .thenComparing(EmpresaDelUsuario::empresaId);
    }
}
