package cl.bancoaustral.tav.simcorecuentas.domain;

public class CargoNoEncontradoException extends RuntimeException {
    public CargoNoEncontradoException() {
        super("No hay un cargo para la operación");
    }
}
