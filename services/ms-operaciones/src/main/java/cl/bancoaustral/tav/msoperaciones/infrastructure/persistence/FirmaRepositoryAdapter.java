package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import cl.bancoaustral.tav.msoperaciones.domain.FirmaAceptada;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.TipoFirma;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistencia de la firma (HU-04) con JDBC: el control de versión va en el propio UPDATE ({@code WHERE version = ?}),
 * así que cada método es una transacción corta e independiente y un fallo no arrastra al resto del lote.
 *
 * <p>El mapeo de la operación, los eventos y el manejo de errores están en {@link OperacionJdbc}.
 */
@Repository
public class FirmaRepositoryAdapter implements FirmaRepositoryPort {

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
        return OperacionJdbc.ejecutar("leer la operación " + operacionId, () -> {
            topeDeSentencia();
            List<Operacion> operaciones = jdbc.query("SELECT " + OperacionJdbc.COLUMNAS
                    + " FROM operacion o WHERE o.id = ? AND o.empresa_id = ?", OperacionJdbc::operacion,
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
        OperacionJdbc.ejecutar("guardar la firma de la operación " + op.id(), () -> {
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
            OperacionJdbc.insertarEvento(jdbc, aceptada.evento());
            return null;
        });
    }

    @Override
    @Transactional
    public void registrarEvento(EventoHistorial evento) {
        OperacionJdbc.ejecutar("registrar un evento de la operación " + evento.operacionId(), () -> {
            topeDeSentencia();
            OperacionJdbc.insertarEvento(jdbc, evento);
            return null;
        });
    }

    @Override
    @Transactional(readOnly = true)
    public List<Operacion> bandejaFirma(UUID empresaId, UUID usuarioId, LocalDate desde) {
        return OperacionJdbc.ejecutar("leer la bandeja de firma", () -> {
            topeDeSentencia();
            return jdbc.query("SELECT " + OperacionJdbc.COLUMNAS + """
                    FROM operacion o
                    WHERE o.empresa_id = ? AND o.estado IN ('REGISTRADA', 'FIRMA_PARCIAL') AND o.fecha_curse >= ?
                      AND NOT EXISTS (SELECT 1 FROM firma f WHERE f.operacion_id = o.id AND f.usuario_id = ?)
                    ORDER BY o.fecha_curse, o.numero
                    """, OperacionJdbc::operacion, empresaId, desde, usuarioId);
        });
    }

    /** Tope por sentencia solo para esta transacción (SET LOCAL), como en el registro (HU-03). */
    private void topeDeSentencia() {
        jdbc.execute("SET LOCAL statement_timeout = " + timeoutSentenciaMs);
    }

    private static Firma firma(ResultSet rs, int fila) throws SQLException {
        return new Firma(rs.getObject("id", UUID.class), rs.getObject("operacion_id", UUID.class),
                rs.getObject("usuario_id", UUID.class), new Rut(rs.getString("rut_firmante")),
                TipoFirma.valueOf(rs.getString("resultado")), rs.getString("grupo_completado"),
                OperacionJdbc.instante(rs, "firmado_en"));
    }
}
