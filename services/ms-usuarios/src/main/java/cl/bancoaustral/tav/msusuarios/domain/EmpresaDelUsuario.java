package cl.bancoaustral.tav.msusuarios.domain;

import java.util.Set;
import java.util.UUID;

/** Empresa a la que pertenece el usuario, con su tipo y funcionalidades en ella. */
public record EmpresaDelUsuario(UUID empresaId, String rut, String razonSocial, TipoUsuario tipo,
                                Set<Funcionalidad> funcionalidades) {
    public EmpresaDelUsuario {
        funcionalidades = Set.copyOf(funcionalidades);
    }
}
