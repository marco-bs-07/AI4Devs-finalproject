package cl.bancoaustral.tav.msoperaciones.domain;

/** Eventos del historial de una operación (readme §3.2, historial_estado.evento). */
public enum TipoEvento {
    REGISTRO, FIRMA, FIRMA_RECHAZADA, LIBERACION, CARGO_PROGRAMADO, RECHAZO_CORE, ANULACION, CADUCIDAD
}
