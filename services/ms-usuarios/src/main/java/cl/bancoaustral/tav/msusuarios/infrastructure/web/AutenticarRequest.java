package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import jakarta.validation.constraints.NotBlank;

public record AutenticarRequest(@NotBlank String rut, @NotBlank String password) {}
