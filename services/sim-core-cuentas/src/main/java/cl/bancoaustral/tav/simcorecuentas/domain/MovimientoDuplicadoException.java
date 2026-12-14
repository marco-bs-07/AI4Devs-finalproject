package cl.bancoaustral.tav.simcorecuentas.domain;

public class MovimientoDuplicadoException extends RuntimeException {
    public MovimientoDuplicadoException() {
        super("Ya existe un movimiento de ese tipo para la operación");
    }
}
