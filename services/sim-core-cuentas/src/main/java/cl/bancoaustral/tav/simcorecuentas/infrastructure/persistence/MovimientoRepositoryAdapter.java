package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import cl.bancoaustral.tav.simcorecuentas.domain.MovimientoDuplicadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
class MovimientoRepositoryAdapter implements MovimientoRepositoryPort {

    private final MovimientoJpaRepository repositorio;

    MovimientoRepositoryAdapter(MovimientoJpaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @Override
    public List<Movimiento> porOperacion(UUID idOperacion) {
        return repositorio.findByIdOperacionOrderByCreadoEn(idOperacion).stream()
                .map(e -> new Movimiento(e.getId(), e.getCuentaNumero(), e.getIdOperacion(),
                        TipoMovimiento.valueOf(e.getTipo()), e.getMonto(), e.getSaldoResultante(), e.getCreadoEn()))
                .toList();
    }

    @Override
    public void registrar(Movimiento m) {
        try {
            // flush inmediato: la violación del UNIQUE (id_operacion, tipo) aparece aquí y no al hacer commit
            repositorio.saveAndFlush(new MovimientoJpaEntity(m.id(), m.cuentaNumero(), m.idOperacion(),
                    m.tipo().name(), m.monto(), m.saldoResultante(), m.creadoEn()));
        } catch (DataIntegrityViolationException e) {
            throw new MovimientoDuplicadoException();
        }
    }
}
