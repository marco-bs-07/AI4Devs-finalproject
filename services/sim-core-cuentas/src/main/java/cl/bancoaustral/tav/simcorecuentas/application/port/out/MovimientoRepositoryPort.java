package cl.bancoaustral.tav.simcorecuentas.application.port.out;

import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import java.util.List;
import java.util.UUID;

public interface MovimientoRepositoryPort {

    List<Movimiento> porOperacion(UUID idOperacion);

    /**
     * Registra el movimiento. Lanza {@code MovimientoDuplicadoException} si ya existe uno del mismo tipo para la
     * operación (UNIQUE (id_operacion, tipo)); la transacción en curso queda abortada.
     */
    void registrar(Movimiento movimiento);
}
