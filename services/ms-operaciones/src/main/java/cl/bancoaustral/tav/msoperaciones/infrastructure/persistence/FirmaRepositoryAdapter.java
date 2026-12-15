package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import cl.bancoaustral.tav.msoperaciones.domain.FirmaAceptada;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import cl.bancoaustral.tav.msoperaciones.domain.TipoFirma;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistencia de la firma (HU-04) con JDBC: el control de versión va en el propio UPDATE ({@code WHERE version = ?}),
 * así que cada método es una transacción corta e independiente y un fallo no arrastra al resto del lote.
 *
 * <p>Los errores se registran con el SQLState, nunca con el mensaje de PostgreSQL (trae la fila, con las cuentas).
 */
@Repository
public class FirmaRepositoryAdapter implements FirmaRepositoryPort {

    private static final Logger log = LoggerFactory.getLogger(FirmaRepositoryAdapter.class);

    private static final String COLUMNAS_OPERACION = """
            o.id, o.numero, o.empresa_id, o.rut_empresa, o.cuenta_cargo, o.rut_beneficiario, o.nombre_beneficiario,
            o.banco_abono_codigo, o.banco_abono_nombre, o.cuenta_abono, o.monto, o.fecha_curse, o.glosa, o.estado,
            o.estado_cargo, o.usuario_registro_id, o.creado_en, o.actualizado_en, o.grupo_firma_completa, o.version
            """;

    private final JdbcTemplate jdbc;
    private final long timeoutSentenciaMs;

    public FirmaRepositoryAdapter(JdbcTemplate jdbc,
            @Value("${tav.registro.timeout-sentencia:1s}") Duration timeoutSentencia) {
        this.jdbc = jdbc;
        this.timeoutSentenciaMs = timeoutSentencia.toMillis();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OperacionConFirmas> buscar(UUID operacionId, UUID empresaId) {
        return ejecutar("leer la operación " + operacionId, () -> {
            topeDeSentencia();
            List<Operacion> operaciones = jdbc.query("SELECT " + COLUMNAS_OPERACION
                    + " FROM operacion o WHERE o.id = ? AND o.empresa_id = ?", FirmaRepositoryAdapter::operacion,
                    operacionId, empresaId);
            if (operaciones.isEmpty()) {
                return Optional.empty();
            }
            List<Firma> firmas = jdbc.query("""
                    SELECT id, operacion_id, usuario_id, rut_firmante, resultado, grupo_completado, firmado_en
                    FROM firma WHERE operacion_id = ? ORDER BY firmado_en, id
                    """, FirmaRepositoryAdapter::firma, operacionId);
            return Optional.of(new OperacionConFirmas(operaciones.getFirst(), firmas));
        });
    }

    @Override
    @Transactional
    public void guardarFirma(FirmaAceptada aceptada, int versionLeida) {
        Operacion op = aceptada.operacion();
        Firma f = aceptada.firma();
        ejecutar("guardar la firma de la operación " + op.id(), () -> {
            topeDeSentencia();
            int filas = jdbc.update("""
                    UPDATE operacion SET estado = ?, grupo_firma_completa = ?, actualizado_en = ?, version = ?
                    WHERE id = ? AND version = ?
                    """, op.estado().name(), op.grupoFirmaCompleta(), Timestamp.from(op.actualizadoEn()),
                    op.version(), op.id(), versionLeida);
            if (filas == 0) {
                throw new ConflictoDeVersionException(op.id());
            }
            try {
                jdbc.update("""
                        INSERT INTO firma (id, operacion_id, usuario_id, rut_firmante, resultado, grupo_completado,
                                           firmado_en)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, f.id(), f.operacionId(), f.usuarioId(), f.rutFirmante().valor(), f.resultado().name(),
                        f.grupoCompletado(), Timestamp.from(f.firmadoEn()));
            } catch (DuplicateKeyException e) {
                // El UPDATE ya pasó, pero la excepción hace rollback de toda la transacción
                throw new FirmaDuplicadaException(op.id());
            }
            insertarEvento(aceptada.evento());
            return null;
        });
    }

    @Override
    @Transactional
    public void registrarEvento(EventoHistorial evento) {
        ejecutar("registrar un evento de la operación " + evento.operacionId(), () -> {
            topeDeSentencia();
            insertarEvento(evento);
            return null;
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<Operacion> bandejaFirma(UUID empresaId, UUID usuarioId, LocalDate desde) {
        return ejecutar("leer la bandeja de firma", () -> {
            topeDeSentencia();
            return jdbc.query("SELECT " + COLUMNAS_OPERACION + """
                    FROM operacion o
                    WHERE o.empresa_id = ? AND o.estado IN ('REGISTRADA', 'FIRMA_PARCIAL') AND o.fecha_curse >= ?
                      AND NOT EXISTS (SELECT 1 FROM firma f WHERE f.operacion_id = o.id AND f.usuario_id = ?)
                    ORDER BY o.fecha_curse, o.numero
                    """, FirmaRepositoryAdapter::operacion, empresaId, desde, usuarioId);
        });
    }

    private void insertarEvento(EventoHistorial e) {
        jdbc.update("""
                INSERT INTO historial_estado (id, operacion_id, estado_anterior, estado_nuevo, evento, usuario_id,
                                              detalle, ocurrido_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, e.id(), e.operacionId(), e.estadoAnterior() == null ? null : e.estadoAnterior().name(),
                e.estadoNuevo().name(), e.evento().name(), e.usuarioId(), e.detalle(), Timestamp.from(e.ocurridoEn()));
    }

    /** Tope por sentencia solo para esta transacción (SET LOCAL), como en el registro (HU-03). */
    private void topeDeSentencia() {
        jdbc.execute("SET LOCAL statement_timeout = " + timeoutSentenciaMs);
    }

    private interface Accion<T> {
        T ejecutar();
    }

    /** Timeouts de la base → servicio no disponible; otros errores → sin el detalle de PostgreSQL. */
    private static <T> T ejecutar(String que, Accion<T> accion) {
        try {
            return accion.ejecutar();
        } catch (QueryTimeoutException | PessimisticLockingFailureException e) {
            log.warn("Timeout de la base al {}: SQLState {}", que, sqlState(e));
            throw new ServicioNoDisponibleException("base de datos de ms-operaciones");
        } catch (DataAccessException e) {
            log.error("No se pudo {}: SQLState {} ({})", que, sqlState(e), e.getClass().getSimpleName());
            throw new IllegalStateException("No se pudo " + que);
        }
    }

    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }

    private static Operacion operacion(ResultSet rs, int fila) throws SQLException {
        var datos = new DatosRegistro(rs.getObject("empresa_id", UUID.class), new Rut(rs.getString("rut_empresa")),
                rs.getObject("usuario_registro_id", UUID.class), rs.getString("cuenta_cargo"),
                new Rut(rs.getString("rut_beneficiario")), rs.getString("nombre_beneficiario"),
                rs.getString("banco_abono_codigo"), rs.getString("banco_abono_nombre"), rs.getString("cuenta_abono"),
                new Monto(rs.getLong("monto")), new FechaCurse(rs.getObject("fecha_curse", LocalDate.class)),
                rs.getString("glosa"));
        return new Operacion(rs.getObject("id", UUID.class), rs.getLong("numero"), datos,
                EstadoOperacion.valueOf(rs.getString("estado")), EstadoCargo.valueOf(rs.getString("estado_cargo")),
                instante(rs, "creado_en"), instante(rs, "actualizado_en"), rs.getString("grupo_firma_completa"),
                rs.getInt("version"));
    }

    private static Firma firma(ResultSet rs, int fila) throws SQLException {
        return new Firma(rs.getObject("id", UUID.class), rs.getObject("operacion_id", UUID.class),
                rs.getObject("usuario_id", UUID.class), new Rut(rs.getString("rut_firmante")),
                TipoFirma.valueOf(rs.getString("resultado")), rs.getString("grupo_completado"),
                instante(rs, "firmado_en"));
    }

    private static Instant instante(ResultSet rs, String columna) throws SQLException {
        return rs.getTimestamp(columna).toInstant();
    }
}
