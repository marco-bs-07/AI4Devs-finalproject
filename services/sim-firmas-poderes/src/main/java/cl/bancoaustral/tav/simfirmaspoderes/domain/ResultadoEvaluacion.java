package cl.bancoaustral.tav.simfirmaspoderes.domain;

/** Resultado de evaluar una firma (readme §2.2). */
public enum ResultadoEvaluacion {
    SIN_PODERES,
    MONTO_EXCEDIDO,
    FIRMA_PARCIAL,
    FIRMA_COMPLETA
}
