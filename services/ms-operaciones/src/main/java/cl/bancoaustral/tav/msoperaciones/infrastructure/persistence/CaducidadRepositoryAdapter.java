package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CaducidadRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.Caducidad;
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
 * Persistencia de la caducidad (HU-08) con JDBC y transacción por método (ADR-0005). El UPDATE compara la versión
 * leída y vuelve a exigir un estado y un cargo caducables (defensa en profundidad, como en HU-07): si otra
 * transacción la cambió, no actualiza ninguna fila y se informa un conflicto.
 */
@Repository
public class CaducidadRepositoryAdapter implements CaducidadRepositoryPort {

    /** RN-21 en SQL: la misma condición que {@code Operacion.esCaducable}, salvo la fecha. */
    static final String CADUCABLE = """
            ((estado IN ('REGISTRADA', 'FIRMA_PARCIAL', 'FIRMADA') AND estado_cargo = 'SIN_CARGO')
              OR (estado = 'LIBERADA' AND estado_cargo = 'PENDIENTE'))""";

    private final JdbcTemplate jdbc;
    private final long timeoutSentenciaMs;
    private final long timeoutCandidatasMs;

    public CaducidadRepositoryAdapter(JdbcTemplate jdbc,
            @Value("${tav.registro.timeout-sentencia:1s}") Duration timeoutSentencia,
            @Value("${tav.caducidad.timeout-candidatas:10s}") Duration timeoutCandidatas) {
        this.jdbc = jdbc;
        this.timeoutSentenciaMs = timeoutSentencia.toMillis();
        this.timeoutCandidatasMs = timeoutCandidatas.toMillis();
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> candidatas(LocalDate hoy) {
        return OperacionJdbc.ejecutar("leer las candidatas de la caducidad", () -> {
            // Sin límite inferior de fecha (P3): con el historial creciendo, la lectura tarda más que 1 s
            jdbc.execute("SET LOCAL statement_timeout = " + timeoutCandidatasMs);
            return jdbc.queryForList("SELECT id FROM operacion WHERE fecha_curse <= ? AND " + CADUCABLE
                    + " ORDER BY fecha_curse, numero", UUID.class, hoy);
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Operacion> buscar(UUID operacionId) {
        return OperacionJdbc.ejecutar("leer la operación " + operacionId, () -> {
            topeDeSentencia();
            return jdbc.query("SELECT " + OperacionJdbc.COLUMNAS + " FROM operacion o WHERE o.id = ?",
                    OperacionJdbc::operacion, operacionId).stream().findFirst();
        });
    }

    @Override
    @Transactional
    public void guardar(Caducidad caducidad, int versionLeida) {
        Operacion op = caducidad.operacion();
        OperacionJdbc.ejecutar("guardar la caducidad de la operación " + op.id(), () -> {
            topeDeSentencia();
            int filas = jdbc.update("UPDATE operacion SET estado = 'CADUCADA', estado_cargo = ?, actualizado_en = ?,"
                    + " version = ? WHERE id = ? AND version = ? AND " + CADUCABLE, op.estadoCargo().name(),
                    Timestamp.from(op.actualizadoEn()), op.version(), op.id(), versionLeida);
            if (filas == 0) {
                throw new ConflictoDeVersionException(op.id());
            }
            OperacionJdbc.insertarEvento(jdbc, caducidad.evento());
            return null;
        });
    }

    /** Tope por sentencia solo para esta transacción (SET LOCAL), como en la firma, la liberación y la anulación. */
    private void topeDeSentencia() {
        jdbc.execute("SET LOCAL statement_timeout = " + timeoutSentenciaMs);
    }
}
