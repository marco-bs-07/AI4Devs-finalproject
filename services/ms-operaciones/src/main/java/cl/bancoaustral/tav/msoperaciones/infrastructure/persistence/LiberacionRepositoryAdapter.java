package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.application.port.out.LiberacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.Liberacion;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistencia de la liberación (HU-05) con JDBC y transacción por método (ADR-0005): el control de versión va en el
 * propio UPDATE ({@code WHERE version = ?}). El paso a EN_PROCESO queda confirmado antes de llamar al core, y el
 * resultado del cargo se guarda en otra transacción.
 */
@Repository
public class LiberacionRepositoryAdapter implements LiberacionRepositoryPort {

    private final JdbcTemplate jdbc;
    private final long timeoutSentenciaMs;

    public LiberacionRepositoryAdapter(JdbcTemplate jdbc,
            @Value("${tav.registro.timeout-sentencia:1s}") Duration timeoutSentencia) {
        this.jdbc = jdbc;
        this.timeoutSentenciaMs = timeoutSentencia.toMillis();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Operacion> buscar(UUID operacionId, UUID empresaId) {
        return OperacionJdbc.ejecutar("leer la operación " + operacionId, () -> {
            topeDeSentencia();
            return jdbc.query("SELECT " + OperacionJdbc.COLUMNAS
                    + " FROM operacion o WHERE o.id = ? AND o.empresa_id = ?", OperacionJdbc::operacion,
                    operacionId, empresaId).stream().findFirst();
        });
    }

    @Override
    @Transactional
    public void guardar(Liberacion liberacion, int versionLeida) {
        Operacion op = liberacion.operacion();
        OperacionJdbc.ejecutar("guardar la liberación de la operación " + op.id(), () -> {
            topeDeSentencia();
            int filas = jdbc.update("""
                    UPDATE operacion SET estado = ?, estado_cargo = ?, motivo_rechazo = ?, usuario_liberacion_id = ?,
                                         liberada_en = ?, actualizado_en = ?, version = ?
                    WHERE id = ? AND version = ?
                    """, op.estado().name(), op.estadoCargo().name(),
                    op.motivoRechazo() == null ? null : op.motivoRechazo().name(), op.usuarioLiberacionId(),
                    op.liberadaEn() == null ? null : Timestamp.from(op.liberadaEn()),
                    Timestamp.from(op.actualizadoEn()), op.version(), op.id(), versionLeida);
            if (filas == 0) {
                throw new ConflictoDeVersionException(op.id());
            }
            if (liberacion.evento() != null) {
                OperacionJdbc.insertarEvento(jdbc, liberacion.evento());
            }
            return null;
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<Operacion> bandeja(UUID empresaId, LocalDate desde) {
        return OperacionJdbc.ejecutar("leer la bandeja de liberación", () -> {
            topeDeSentencia();
            return jdbc.query("SELECT " + OperacionJdbc.COLUMNAS + """
                    FROM operacion o
                    WHERE o.empresa_id = ? AND o.estado = 'FIRMADA' AND o.estado_cargo = 'SIN_CARGO'
                      AND o.fecha_curse >= ?
                    ORDER BY o.fecha_curse, o.numero
                    """, OperacionJdbc::operacion, empresaId, desde);
        });
    }

    /** Tope por sentencia solo para esta transacción (SET LOCAL), como en el registro y la firma. */
    private void topeDeSentencia() {
        jdbc.execute("SET LOCAL statement_timeout = " + timeoutSentenciaMs);
    }
}
