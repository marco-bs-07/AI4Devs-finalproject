package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;

/** Persistencia de operaciones y de su historial. */
public interface OperacionRepositoryPort {

    /**
     * Guarda la operación nueva y su primer evento en una sola transacción.
     *
     * @return la operación con el número asignado por la base de datos.
     */
    Operacion registrar(Operacion operacion, EventoHistorial evento);
}
