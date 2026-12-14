package cl.bancoaustral.tav.simcorecuentas.application.port.out;

import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.Rut;
import java.util.List;
import java.util.Optional;

public interface CuentaRepositoryPort {

    List<Cuenta> porTitular(Rut rutTitular);

    Optional<Cuenta> porNumero(String numero);

    /** Lee la cuenta con bloqueo de escritura (SELECT … FOR UPDATE). Solo dentro de una transacción. */
    Optional<Cuenta> bloquearParaActualizar(String numero);

    /** Persiste el saldo de una cuenta leída con {@link #bloquearParaActualizar}. */
    void actualizarSaldo(Cuenta cuenta);
}
