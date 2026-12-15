package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;

/**
 * La petición no llegó a salir: conexión rechazada, timeout de conexión, sin ruta o host que no resuelve (spec HU-05).
 * Es un servicio no disponible, pero con la certeza de que el otro lado no recibió nada: el cargo no se aplicó.
 */
public class PeticionNoEnviadaException extends ServicioNoDisponibleException {

    public PeticionNoEnviadaException(String servicio) {
        super(servicio);
    }
}
