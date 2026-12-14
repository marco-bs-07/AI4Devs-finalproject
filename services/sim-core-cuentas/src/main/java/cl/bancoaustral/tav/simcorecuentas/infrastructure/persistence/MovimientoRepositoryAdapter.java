package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import cl.bancoaustral.tav.simcorecuentas.domain.MovimientoDuplicadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class MovimientoRepositoryAdapter implements MovimientoRepositoryPort {

    static final String UNIQUE_OPERACION_TIPO = "movimiento_operacion_tipo_uk";

    private final MovimientoJpaRepository repositorio;
    private final ReversaSinCargoJpaRepository reversasSinCargo;
    private final JdbcTemplate jdbc;

    MovimientoRepositoryAdapter(MovimientoJpaRepository repositorio, ReversaSinCargoJpaRepository reversasSinCargo,
            JdbcTemplate jdbc) {
        this.repositorio = repositorio;
        this.reversasSinCargo = reversasSinCargo;
        this.jdbc = jdbc;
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
            // Solo el UNIQUE de idempotencia es un "duplicado"; cualquier otra violación (FK, CHECK) es un error real
            if (e.getCause() instanceof ConstraintViolationException cve
                    && UNIQUE_OPERACION_TIPO.equalsIgnoreCase(cve.getConstraintName())) {
                throw new MovimientoDuplicadoException();
            }
            throw e;
        }
    }

    @Override
    public void bloquearOperacion(UUID idOperacion) {
        // Bloqueo consultivo de PostgreSQL ligado a la transacción: se libera solo al hacer commit o rollback
        jdbc.queryForObject("select 1 from pg_advisory_xact_lock(hashtextextended(?, 0))", Integer.class,
                idOperacion.toString());
    }

    @Override
    public boolean reversadaSinCargo(UUID idOperacion) {
        return reversasSinCargo.existsById(idOperacion);
    }

    @Override
    public void registrarReversaSinCargo(UUID idOperacion, Instant cuando) {
        reversasSinCargo.saveAndFlush(new ReversaSinCargoJpaEntity(idOperacion, cuando));
    }
}
