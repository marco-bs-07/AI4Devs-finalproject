package cl.bancoaustral.tav.msoperaciones.domain;

/** Estado del cargo en el core, separado del estado de negocio (readme §3.2). */
public enum EstadoCargo {
    SIN_CARGO, PENDIENTE, EN_PROCESO, APLICADO, RECHAZADO, REVERSADO
}
