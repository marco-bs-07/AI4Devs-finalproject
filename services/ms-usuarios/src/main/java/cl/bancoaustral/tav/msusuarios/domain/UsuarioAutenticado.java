package cl.bancoaustral.tav.msusuarios.domain;

import java.util.UUID;

public record UsuarioAutenticado(UUID id, String rut, String nombre) {}
