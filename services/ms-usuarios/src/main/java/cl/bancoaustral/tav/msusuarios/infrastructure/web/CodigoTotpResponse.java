package cl.bancoaustral.tav.msusuarios.infrastructure.web;

/** {@code codigo} es texto: conserva los ceros a la izquierda. */
public record CodigoTotpResponse(String codigo, int segundosRestantes) {}
