package cl.bancoaustral.tav.simcorecuentas.domain;

/** Respuesta del core a un cargo (readme §2.2). Los rechazos son respuestas válidas, no errores. */
public enum ResultadoCargo { OK, SALDO_INSUFICIENTE, CUENTA_BLOQUEADA }
