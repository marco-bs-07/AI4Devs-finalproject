package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/** poderes.grupo_miembro (readme §3): PK (grupo_id, rut_apoderado). */
@Entity
@Immutable
@Table(name = "grupo_miembro")
@IdClass(GrupoMiembroJpaEntity.Clave.class)
public class GrupoMiembroJpaEntity {

    @Id
    @Column(name = "grupo_id")
    private UUID grupoId;

    @Id
    @Column(name = "rut_apoderado", length = 12)
    private String rutApoderado;

    @Column(nullable = false, length = 120)
    private String nombre;

    protected GrupoMiembroJpaEntity() {}

    public UUID getGrupoId() { return grupoId; }
    public String getRutApoderado() { return rutApoderado; }
    public String getNombre() { return nombre; }

    public record Clave(UUID grupoId, String rutApoderado) implements Serializable {
        public Clave() {
            this(null, null);
        }
    }
}
