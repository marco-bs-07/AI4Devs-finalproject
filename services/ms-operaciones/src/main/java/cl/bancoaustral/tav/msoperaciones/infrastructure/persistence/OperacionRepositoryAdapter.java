package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.application.port.out.OperacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.time.Duration;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Guarda la operación y su evento en la misma transacción (atomicidad, spec HU-03). Usa {@code persist} y no
 * {@code save}: el id lo asigna el dominio y un {@code merge} haría un SELECT previo innecesario.
 */
@Repository
public class OperacionRepositoryAdapter implements OperacionRepositoryPort {

    private static final Logger log = LoggerFactory.getLogger(OperacionRepositoryAdapter.class);

    /** query_canceled (statement_timeout) y lock_not_available: la base no respondió a tiempo. */
    private static final Set<String> SQLSTATE_TIMEOUT = Set.of("57014", "55P03");

    private final EntityManager em;
    private final long timeoutSentenciaMs;

    public OperacionRepositoryAdapter(EntityManager em,
            @Value("${tav.registro.timeout-sentencia:1s}") Duration timeoutSentencia) {
        this.em = em;
        this.timeoutSentenciaMs = timeoutSentencia.toMillis();
    }

    @Override
    @Transactional
    public Operacion registrar(Operacion operacion, EventoHistorial evento) {
        DatosRegistro d = operacion.datos();
        var entidad = new OperacionJpaEntity(operacion.id(), d.empresaId(), d.rutEmpresa().valor(), d.cuentaCargo(),
                d.rutBeneficiario().valor(), d.nombreBeneficiario(), d.bancoAbonoCodigo(), d.bancoAbonoNombre(),
                d.cuentaAbono(), d.monto().valor(), Operacion.MONEDA, d.fechaCurse().valor(), d.glosa(),
                operacion.estado().name(), operacion.estadoCargo().name(), d.usuarioId(), operacion.creadoEn(),
                operacion.actualizadoEn());
        try {
            // Tope por sentencia solo para esta transacción (SET LOCAL): no afecta a Flyway ni a los jobs
            em.createNativeQuery("SET LOCAL statement_timeout = " + timeoutSentenciaMs).executeUpdate();
            em.persist(entidad);
            em.persist(new HistorialEstadoJpaEntity(evento.id(), evento.operacionId(),
                    evento.estadoAnterior() == null ? null : evento.estadoAnterior().name(),
                    evento.estadoNuevo().name(), evento.evento().name(), evento.usuarioId(), evento.detalle(),
                    evento.ocurridoEn()));
            // flush para obtener el número generado por la base de datos (y fallar aquí si una restricción no se cumple)
            em.flush();
        } catch (PersistenceException e) {
            if (esTimeout(e)) {
                log.warn("Timeout de la base al registrar la operación {}: {}", operacion.id(), restriccion(e));
                throw new ServicioNoDisponibleException("base de datos de ms-operaciones");
            }
            // PostgreSQL incluye la fila (con las cuentas completas) en el detalle: no se propaga ni se registra
            log.error("No se pudo registrar la operación {}: {}", operacion.id(), restriccion(e));
            throw new IllegalStateException("No se pudo registrar la operación " + operacion.id());
        }
        return new Operacion(operacion.id(), entidad.getNumero(), d, operacion.estado(), operacion.estadoCargo(),
                operacion.creadoEn(), operacion.actualizadoEn());
    }

    private static boolean esTimeout(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLTransientConnectionException
                    || t instanceof SQLException sql && SQLSTATE_TIMEOUT.contains(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    /** SQLState y nombre de la restricción, sin el mensaje de PostgreSQL (que trae la fila). */
    private static String restriccion(Throwable e) {
        String sqlState = null;
        String nombre = null;
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ConstraintViolationException cv && cv.getConstraintName() != null) {
                nombre = cv.getConstraintName();
            }
            if (t instanceof SQLException sql && sqlState == null) {
                sqlState = sql.getSQLState();
            }
        }
        return "SQLState " + sqlState + (nombre == null ? "" : ", restricción " + nombre) + " ("
                + e.getClass().getSimpleName() + ")";
    }
}
