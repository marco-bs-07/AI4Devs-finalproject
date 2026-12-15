package cl.bancoaustral.tav.msusuarios.infrastructure.persistence;

import cl.bancoaustral.tav.msusuarios.application.port.out.SemillaTotpRepositoryPort;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Columnas totp_* de usuarios.usuario con SQL directo: el antirreplay es un UPDATE condicional (atómico en
 * PostgreSQL), sin leer y escribir en dos pasos.
 */
@Component
public class SemillaTotpRepositoryAdapter implements SemillaTotpRepositoryPort {

    private final JdbcTemplate jdbc;

    public SemillaTotpRepositoryAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<EstadoTotp> estado(UUID usuarioId) {
        return jdbc.query("""
                select totp_secreto_cifrado, totp_ultimo_paso from usuario where id = ? and activo""",
                (rs, n) -> new EstadoTotp(rs.getBytes(1), rs.getObject(2, Long.class)), usuarioId)
                .stream().findFirst();
    }

    @Override
    public void guardarSemilla(UUID usuarioId, byte[] semillaCifrada) {
        jdbc.update("update usuario set totp_secreto_cifrado = ?, totp_ultimo_paso = null where id = ?",
                semillaCifrada, usuarioId);
    }

    @Override
    public boolean registrarPaso(UUID usuarioId, long paso) {
        return jdbc.update("""
                update usuario set totp_ultimo_paso = ?
                where id = ? and (totp_ultimo_paso is null or totp_ultimo_paso < ?)""",
                paso, usuarioId, paso) == 1;
    }

    @Override
    public List<EstadoTotp.DeUsuario> candidatosATokenVirtual() {
        return jdbc.query("""
                select u.id, u.totp_secreto_cifrado from usuario u
                where u.activo and exists (
                    select 1 from usuario_empresa ue join empresa e on e.id = ue.empresa_id
                    where ue.usuario_id = u.id and ue.activo and e.activa and ue.tipo = 'APODERADO')
                order by u.id""",
                (rs, n) -> new EstadoTotp.DeUsuario(rs.getObject(1, UUID.class), rs.getBytes(2)));
    }
}
