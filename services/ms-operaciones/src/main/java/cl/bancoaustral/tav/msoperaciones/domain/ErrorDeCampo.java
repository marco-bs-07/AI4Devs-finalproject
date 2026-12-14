package cl.bancoaustral.tav.msoperaciones.domain;

/** Error de validación de un campo de la solicitud: {campo, codigo} (readme §4, errores[]). */
public record ErrorDeCampo(String campo, String codigo) {}
