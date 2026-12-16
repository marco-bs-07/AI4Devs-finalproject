package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import java.util.UUID;

/** Usuario de la empresa para la consulta de operaciones (HU-06): solo id, RUT y nombre. */
public record UsuarioEmpresaResponse(UUID id, String rut, String nombre) {}
