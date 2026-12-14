package cl.bancoaustral.tav.simcorecuentas.domain;

public class CargoReversadoException extends RuntimeException {
    public CargoReversadoException() {
        super("El cargo de la operación ya fue reversado");
    }
}
