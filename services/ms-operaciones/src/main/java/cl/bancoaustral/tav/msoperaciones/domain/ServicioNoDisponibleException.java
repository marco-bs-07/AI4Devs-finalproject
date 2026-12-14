package cl.bancoaustral.tav.msoperaciones.domain;

/** Un servicio del que depende el registro no respondió o respondió con un error inesperado → 503. */
public class ServicioNoDisponibleException extends RuntimeException {

    private final String servicio;

    public ServicioNoDisponibleException(String servicio) {
        super("Servicio no disponible: " + servicio);
        this.servicio = servicio;
    }

    public String servicio() {
        return servicio;
    }
}
