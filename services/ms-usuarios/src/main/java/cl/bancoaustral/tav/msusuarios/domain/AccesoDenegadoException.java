package cl.bancoaustral.tav.msusuarios.domain;

/** El solicitante no puede ver los datos pedidos (otra empresa o sin la funcionalidad). */
public class AccesoDenegadoException extends RuntimeException {

    public AccesoDenegadoException(String mensaje) {
        super(mensaje);
    }
}
