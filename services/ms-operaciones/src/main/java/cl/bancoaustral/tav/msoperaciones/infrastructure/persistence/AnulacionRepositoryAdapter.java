package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.application.port.out.AnulacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.Anulacion;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistencia de la anulación (HU-07) con JDBC y transacción por método (ADR-0005). El UPDATE compara la versión
 * leída y, como defensa en profundidad, vuelve a exigir un estado anulable y el cargo SIN_CARGO: si otra transacción
 * la cambió, no actualiza ninguna fila y se informa un conflicto.
 */
@Repository
public class AnulacionRepositoryAdapter implements AnulacionRepositoryPort {

    private final JdbcTemplate jdbc;
    private final long timeoutSentenciaMs;

    public AnulacionRepositoryAdapter(JdbcTemplate jdbc,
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
    public void guardar(Anulacion anulacion, int versionLeida) {
        Operacion op = anulacion.operacion();
        OperacionJdbc.ejecutar("guardar la anulación de la operación " + op.id(), () -> {
            topeDeSentencia();
            int filas = jdbc.update("""
                    UPDATE operacion SET estado = 'ANULADA', actualizado_en = ?, version = ?
                    WHERE id = ? AND version = ? AND estado IN ('REGISTRADA', 'FIRMA_PARCIAL', 'FIRMADA')
                      AND estado_cargo = 'SIN_CARGO'
                    """, Timestamp.from(op.actualizadoEn()), op.version(), op.id(), versionLeida);
            if (filas == 0) {
                throw new ConflictoDeVersionException(op.id());
            }
            OperacionJdbc.insertarEvento(jdbc, anulacion.evento());
            return null;
        });
    }

    /** Tope por sentencia solo para esta transacción (SET LOCAL), como en la firma y la liberación. */
    private void topeDeSentencia() {
        jdbc.execute("SET LOCAL statement_timeout = " + timeoutSentenciaMs);
    }
}
