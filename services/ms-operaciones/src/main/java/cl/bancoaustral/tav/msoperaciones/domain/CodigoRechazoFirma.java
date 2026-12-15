package cl.bancoaustral.tav.msoperaciones.domain;

/** Motivos por los que una operación del lote no se firma, con su mensaje (spec HU-04, decisión 6). */
public enum CodigoRechazoFirma {
    SIN_PODERES("No tiene poderes sobre la cuenta cargo"),
    MONTO_EXCEDIDO("El monto excede el límite de sus poderes"),
    FIRMA_DUPLICADA("Ya firmó esta operación"),
    ESTADO_INVALIDO("La operación ya no admite firmas"),
    CORTE_HORARIO("Después de las 16:00 no se firman operaciones con fecha de curse de hoy"),
    OPERACION_NO_ENCONTRADA("Operación no encontrada"),
    SERVICIO_NO_DISPONIBLE("No se pudo evaluar la firma; intente nuevamente");

    private final String mensaje;

    CodigoRechazoFirma(String mensaje) {
        this.mensaje = mensaje;
    }

    public String mensaje() {
        return mensaje;
    }
}
