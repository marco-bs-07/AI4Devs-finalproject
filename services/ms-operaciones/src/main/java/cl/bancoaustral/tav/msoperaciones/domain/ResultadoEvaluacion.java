package cl.bancoaustral.tav.msoperaciones.domain;

/** Resultado de sim-firmas-poderes para una firma (readme §2.2). */
public enum ResultadoEvaluacion {
    SIN_PODERES, MONTO_EXCEDIDO, FIRMA_PARCIAL, FIRMA_COMPLETA;

    public boolean aceptada() {
        return this == FIRMA_PARCIAL || this == FIRMA_COMPLETA;
    }
}
