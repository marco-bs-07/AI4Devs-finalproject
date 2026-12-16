package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.MotivoRechazoCore;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import cl.bancoaustral.tav.msoperaciones.domain.TipoEvento;
import cl.bancoaustral.tav.msoperaciones.domain.TipoFirma;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Lectura de operaciones e inserción de eventos con JDBC, común a los adaptadores de la firma (HU-04) y la
 * liberación (HU-05; ADR-0005). Los errores se registran con el SQLState, nunca con el mensaje de PostgreSQL (trae
 * la fila, con las cuentas).
 */
final class OperacionJdbc {

    private static final Logger log = LoggerFactory.getLogger(OperacionJdbc.class);

    static final String COLUMNAS = """
            o.id, o.numero, o.empresa_id, o.rut_empresa, o.cuenta_cargo, o.rut_beneficiario, o.nombre_beneficiario,
            o.banco_abono_codigo, o.banco_abono_nombre, o.cuenta_abono, o.monto, o.fecha_curse, o.glosa, o.estado,
            o.estado_cargo, o.usuario_registro_id, o.creado_en, o.actualizado_en, o.grupo_firma_completa, o.version,
            o.motivo_rechazo, o.usuario_liberacion_id, o.liberada_en
            """;

    private OperacionJdbc() {
    }

    static Operacion operacion(ResultSet rs, int fila) throws SQLException {
        var datos = new DatosRegistro(rs.getObject("empresa_id", UUID.class), new Rut(rs.getString("rut_empresa")),
                rs.getObject("usuario_registro_id", UUID.class), rs.getString("cuenta_cargo"),
                new Rut(rs.getString("rut_beneficiario")), rs.getString("nombre_beneficiario"),
                rs.getString("banco_abono_codigo"), rs.getString("banco_abono_nombre"), rs.getString("cuenta_abono"),
                new Monto(rs.getLong("monto")), new FechaCurse(rs.getObject("fecha_curse", LocalDate.class)),
                rs.getString("glosa"));
        String motivo = rs.getString("motivo_rechazo");
        Timestamp liberada = rs.getTimestamp("liberada_en");
        return new Operacion(rs.getObject("id", UUID.class), rs.getLong("numero"), datos,
                EstadoOperacion.valueOf(rs.getString("estado")), EstadoCargo.valueOf(rs.getString("estado_cargo")),
                instante(rs, "creado_en"), instante(rs, "actualizado_en"), rs.getString("grupo_firma_completa"),
                rs.getInt("version"), motivo == null ? null : MotivoRechazoCore.valueOf(motivo),
                rs.getObject("usuario_liberacion_id", UUID.class), liberada == null ? null : liberada.toInstant());
    }

    static Firma firma(ResultSet rs, int fila) throws SQLException {
        return new Firma(rs.getObject("id", UUID.class), rs.getObject("operacion_id", UUID.class),
                rs.getObject("usuario_id", UUID.class), new Rut(rs.getString("rut_firmante")),
                TipoFirma.valueOf(rs.getString("resultado")), rs.getString("grupo_completado"),
                instante(rs, "firmado_en"));
    }

    static EventoHistorial evento(ResultSet rs, int fila) throws SQLException {
        String anterior = rs.getString("estado_anterior");
        return new EventoHistorial(rs.getObject("id", UUID.class), rs.getObject("operacion_id", UUID.class),
                anterior == null ? null : EstadoOperacion.valueOf(anterior),
                EstadoOperacion.valueOf(rs.getString("estado_nuevo")), TipoEvento.valueOf(rs.getString("evento")),
                rs.getObject("usuario_id", UUID.class), rs.getString("detalle"), instante(rs, "ocurrido_en"));
    }

    static void insertarEvento(JdbcTemplate jdbc, EventoHistorial e) {
        jdbc.update("""
                INSERT INTO historial_estado (id, operacion_id, estado_anterior, estado_nuevo, evento, usuario_id,
                                              detalle, ocurrido_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, e.id(), e.operacionId(), e.estadoAnterior() == null ? null : e.estadoAnterior().name(),
                e.estadoNuevo().name(), e.evento().name(), e.usuarioId(), e.detalle(), Timestamp.from(e.ocurridoEn()));
    }

    /** Timeouts de la base → servicio no disponible; otros errores → sin el detalle de PostgreSQL. */
    static <T> T ejecutar(String que, Supplier<T> accion) {
        try {
            return accion.get();
        } catch (QueryTimeoutException | PessimisticLockingFailureException e) {
            log.warn("Timeout de la base al {}: SQLState {}", que, sqlState(e));
            throw new ServicioNoDisponibleException("base de datos de ms-operaciones");
        } catch (DataAccessException e) {
            log.error("No se pudo {}: SQLState {} ({})", que, sqlState(e), e.getClass().getSimpleName());
            throw new IllegalStateException("No se pudo " + que);
        }
    }

    static Instant instante(ResultSet rs, String columna) throws SQLException {
        return rs.getTimestamp(columna).toInstant();
    }

    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
