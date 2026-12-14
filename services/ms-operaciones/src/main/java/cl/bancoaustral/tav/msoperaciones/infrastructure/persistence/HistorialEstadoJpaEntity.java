package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Tabla operaciones.historial_estado (readme §3.2): solo inserciones. */
@Entity
@Table(name = "historial_estado")
public class HistorialEstadoJpaEntity {

    @Id
    private UUID id;

    @Column(name = "operacion_id", nullable = false)
    private UUID operacionId;

    @Column(name = "estado_anterior", length = 15)
    private String estadoAnterior;

    @Column(name = "estado_nuevo", nullable = false, length = 15)
    private String estadoNuevo;

    @Column(nullable = false, length = 30)
    private String evento;

    @Column(name = "usuario_id")
    private UUID usuarioId;

    @Column(length = 255)
    private String detalle;

    @Column(name = "ocurrido_en", nullable = false)
    private Instant ocurridoEn;

    protected HistorialEstadoJpaEntity() {
    }

    HistorialEstadoJpaEntity(UUID id, UUID operacionId, String estadoAnterior, String estadoNuevo, String evento,
            UUID usuarioId, String detalle, Instant ocurridoEn) {
        this.id = id;
        this.operacionId = operacionId;
        this.estadoAnterior = estadoAnterior;
        this.estadoNuevo = estadoNuevo;
        this.evento = evento;
        this.usuarioId = usuarioId;
        this.detalle = detalle;
        this.ocurridoEn = ocurridoEn;
    }
}
