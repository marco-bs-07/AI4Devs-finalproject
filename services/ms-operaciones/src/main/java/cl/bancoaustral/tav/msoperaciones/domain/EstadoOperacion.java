package cl.bancoaustral.tav.msoperaciones.domain;

/** Estados de negocio de la operación (readme §1.2.3). */
public enum EstadoOperacion {
    REGISTRADA, FIRMA_PARCIAL, FIRMADA, LIBERADA, RECHAZADA, ANULADA, CADUCADA
}
