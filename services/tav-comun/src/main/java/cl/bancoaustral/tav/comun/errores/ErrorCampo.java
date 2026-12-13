package cl.bancoaustral.tav.comun.errores;

/** Error de validación de un campo concreto, dentro de errores[] (readme §4). */
public record ErrorCampo(String campo, String codigo) {}
