package cl.bancoaustral.tav.msoperaciones.domain;

/** Motivo por el que el core rechazó la liberación (readme §3.2, operacion.motivo_rechazo; RN-18 y RN-19). */
public enum MotivoRechazoCore {
    SALDO_INSUFICIENTE, CUENTA_BLOQUEADA, TIMEOUT_CORE
}
