package cl.bancoaustral.tav.msoperaciones.domain;

/** Motivos por los que una operación del lote no se libera, con su mensaje (spec HU-05, Contratos). */
public enum CodigoRechazoLiberacion {
    ESTADO_INVALIDO("La operación no está firmada o ya fue procesada"),
    CORTE_HORARIO("Después de las 16:00 no se liberan operaciones con fecha de curse de hoy"),
    OPERACION_NO_ENCONTRADA("Operación no encontrada"),
    SALDO_INSUFICIENTE("Saldo insuficiente en la cuenta cargo"),
    CUENTA_BLOQUEADA("La cuenta cargo está bloqueada"),
    TIMEOUT_CORE("El core no confirmó el cargo; se instruyó su reversa"),
    SERVICIO_NO_DISPONIBLE("No se pudo procesar la liberación; intente nuevamente");

    private final String mensaje;

    CodigoRechazoLiberacion(String mensaje) {
        this.mensaje = mensaje;
    }

    public String mensaje() {
        return mensaje;
    }

    /** El código de la respuesta para un rechazo del core. */
    public static CodigoRechazoLiberacion de(MotivoRechazoCore motivo) {
        return valueOf(motivo.name());
    }
}
