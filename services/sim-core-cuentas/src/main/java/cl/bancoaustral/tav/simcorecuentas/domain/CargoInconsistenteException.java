package cl.bancoaustral.tav.simcorecuentas.domain;

public class CargoInconsistenteException extends RuntimeException {
    public CargoInconsistenteException() {
        super("La operación ya tiene un cargo con otra cuenta u otro monto");
    }
}
