package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import java.util.UUID;

public record UsuarioResponse(UUID id, String rut, String nombre) {}
