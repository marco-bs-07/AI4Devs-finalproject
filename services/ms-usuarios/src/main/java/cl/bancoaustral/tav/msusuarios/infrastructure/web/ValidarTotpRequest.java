package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Seis dígitos ASCII exactos ({@code \d} aceptaría dígitos Unicode: se usa [0-9]). */
public record ValidarTotpRequest(@NotBlank @Pattern(regexp = "^(\\s*|[0-9]{6})$") String codigo) {}
