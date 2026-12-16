package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.application.DetalleOperacion;
import cl.bancoaustral.tav.msoperaciones.application.Pagina;
import cl.bancoaustral.tav.msoperaciones.application.port.out.ConsultaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.FiltroConsulta;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lectura de la consulta (HU-06) con JDBC, en transacciones de solo lectura con el mismo tope por sentencia que el
 * resto del servicio (ADR-0005). El listado y su total se leen en la misma transacción.
 */
@Repository
public class ConsultaRepositoryAdapter implements ConsultaRepositoryPort {

    private final JdbcTemplate jdbc;
    private final long timeoutSentenciaMs;

    public ConsultaRepositoryAdapter(JdbcTemplate jdbc,
            @Value("${tav.registro.timeout-sentencia:1s}") Duration timeoutSentencia) {
        this.jdbc = jdbc;
        this.timeoutSentenciaMs = timeoutSentencia.toMillis();
    }

    /**
     * El conteo y la página se leen con REPEATABLE_READ: con READ COMMITTED cada sentencia ve su propio snapshot y una
     * operación registrada entre las dos dejaría el total inconsistente con la página.
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Pagina<Operacion> listar(UUID empresaId, FiltroConsulta filtro) {
        return OperacionJdbc.ejecutar("listar las operaciones", () -> {
            topeDeSentencia();
            var condiciones = new StringBuilder(" FROM operacion o WHERE o.empresa_id = ?");
            List<Object> parametros = new ArrayList<>(List.of(empresaId));
            if (filtro.estado() != null) {
                condiciones.append(" AND o.estado = ?");
                parametros.add(filtro.estado().name());
            }
            if (filtro.desde() != null) {
                condiciones.append(" AND o.fecha_curse >= ?");
                parametros.add(filtro.desde());
            }
            if (filtro.hasta() != null) {
                condiciones.append(" AND o.fecha_curse <= ?");
                parametros.add(filtro.hasta());
            }
            Long total = jdbc.queryForObject("SELECT count(*)" + condiciones, Long.class, parametros.toArray());
            List<Object> conPagina = new ArrayList<>(parametros);
            conPagina.add(filtro.tamano());
            conPagina.add(filtro.desplazamiento());
            List<Operacion> contenido = jdbc.query("SELECT " + OperacionJdbc.COLUMNAS + condiciones
                    + " ORDER BY o.numero DESC LIMIT ? OFFSET ?", OperacionJdbc::operacion, conPagina.toArray());
            return new Pagina<>(contenido, filtro.pagina(), filtro.tamano(), total == null ? 0 : total);
        });
    }

    /**
     * El historial va por instante, con el REGISTRO siempre primero y después por id: las semillas insertan el
     * registro y la primera firma con el mismo {@code now()} y los ids son aleatorios.
     */
    @Override
    @Transactional(readOnly = true)
    public Optional<DetalleOperacion> detalle(UUID operacionId, UUID empresaId) {
        return OperacionJdbc.ejecutar("leer el detalle de la operación " + operacionId, () -> {
            topeDeSentencia();
            var operaciones = jdbc.query("SELECT " + OperacionJdbc.COLUMNAS
                    + " FROM operacion o WHERE o.id = ? AND o.empresa_id = ?", OperacionJdbc::operacion,
                    operacionId, empresaId);
            if (operaciones.isEmpty()) {
                return Optional.<DetalleOperacion>empty();
            }
            var firmas = jdbc.query("""
                    SELECT id, operacion_id, usuario_id, rut_firmante, resultado, grupo_completado, firmado_en
                    FROM firma WHERE operacion_id = ? ORDER BY firmado_en, id
                    """, OperacionJdbc::firma, operacionId);
            var historial = jdbc.query("""
                    SELECT id, operacion_id, estado_anterior, estado_nuevo, evento, usuario_id, detalle, ocurrido_en
                    FROM historial_estado WHERE operacion_id = ?
                    ORDER BY ocurrido_en, CASE WHEN evento = 'REGISTRO' THEN 0 ELSE 1 END, id
                    """, OperacionJdbc::evento, operacionId);
            return Optional.of(new DetalleOperacion(operaciones.getFirst(), firmas, historial));
        });
    }

    private void topeDeSentencia() {
        jdbc.execute("SET LOCAL statement_timeout = " + timeoutSentenciaMs);
    }
}
