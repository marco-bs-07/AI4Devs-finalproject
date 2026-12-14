package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.CuentaRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.EstadoCuenta;
import cl.bancoaustral.tav.simcorecuentas.domain.Rut;
import cl.bancoaustral.tav.simcorecuentas.domain.RutInvalidoException;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class CuentaRepositoryAdapter implements CuentaRepositoryPort {

    private final CuentaJpaRepository repositorio;

    CuentaRepositoryAdapter(CuentaJpaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    public List<Cuenta> porTitular(Rut rutTitular) {
        return repositorio.findByRutTitularOrderByNumero(rutTitular.valor()).stream().map(CuentaRepositoryAdapter::aDominio)
                .toList();
    }

    @Override
    public Optional<Cuenta> porNumero(String numero) {
        return repositorio.findById(numero).map(CuentaRepositoryAdapter::aDominio);
    }

    @Override
    public Optional<Cuenta> bloquearParaActualizar(String numero) {
        return repositorio.bloquear(numero).map(CuentaRepositoryAdapter::aDominio);
    }

    @Override
    public void actualizarSaldo(Cuenta cuenta) {
        // La entidad ya está en el contexto de persistencia (bloquearParaActualizar): el cambio se escribe al hacer commit
        CuentaJpaEntity entidad = repositorio.findById(cuenta.numero()).orElseThrow();
        entidad.setSaldo(cuenta.saldo());
        repositorio.flush();
    }

    static Cuenta aDominio(CuentaJpaEntity e) {
        Rut titular;
        try {
            titular = new Rut(e.getRutTitular());
        } catch (RutInvalidoException ex) {
            // Dato corrupto en la BD (el CHECK valida el formato, no el DV): error interno, no un 400 del cliente
            throw new IllegalStateException("RUT titular inválido en la cuenta " + Cuenta.enmascarar(e.getNumero()));
        }
        return new Cuenta(e.getNumero(), titular, e.getMoneda(), e.getSaldo(), EstadoCuenta.valueOf(e.getEstado()),
                e.isSimularTimeout());
    }
}
