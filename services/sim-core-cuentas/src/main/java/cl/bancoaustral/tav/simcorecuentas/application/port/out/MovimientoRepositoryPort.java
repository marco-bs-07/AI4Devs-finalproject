package cl.bancoaustral.tav.simcorecuentas.application.port.out;

import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface MovimientoRepositoryPort {

    List<Movimiento> porOperacion(UUID idOperacion);

    /**
     * Registra el movimiento. Lanza {@code MovimientoDuplicadoException} si ya existe uno del mismo tipo para la
     * operación (UNIQUE (id_operacion, tipo)); la transacción en curso queda abortada.
     */
    void registrar(Movimiento movimiento);

    /**
     * Serializa, hasta el fin de la transacción en curso, el cargo y la reversa de una misma operación. Así una
     * reversa nunca adelanta a un cargo que sigue en vuelo (hallazgo 1 de la revisión de HU-12a).
     */
    void bloquearOperacion(UUID idOperacion);

    /** ¿Llegó una reversa antes que cualquier cargo de la operación? */
    boolean reversadaSinCargo(UUID idOperacion);

    /** Marca la operación como reversada sin cargo: un cargo posterior se rechaza (409 CARGO_REVERSADO). */
    void registrarReversaSinCargo(UUID idOperacion, Instant cuando);
}
