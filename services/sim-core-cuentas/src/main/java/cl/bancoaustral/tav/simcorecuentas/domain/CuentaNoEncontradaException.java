package cl.bancoaustral.tav.simcorecuentas.domain;

public class CuentaNoEncontradaException extends RuntimeException {
    public CuentaNoEncontradaException() {
        super("Cuenta no encontrada");
    }
}
