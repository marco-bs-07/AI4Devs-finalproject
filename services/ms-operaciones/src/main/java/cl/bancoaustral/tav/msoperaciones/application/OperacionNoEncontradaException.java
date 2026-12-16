package cl.bancoaustral.tav.msoperaciones.application;

/** La operación no existe o es de otra empresa (HU-06): 404 OPERACION_NO_ENCONTRADA, sin distinguir los casos. */
public class OperacionNoEncontradaException extends RuntimeException {

    public OperacionNoEncontradaException() {
        super("La operación no existe");
    }
}
