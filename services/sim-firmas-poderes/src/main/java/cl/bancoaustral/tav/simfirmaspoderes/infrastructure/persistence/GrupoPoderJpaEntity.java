package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** poderes.grupo_poder (readme §3). Solo lectura: los grupos se cargan con la semilla. */
@Entity
@Immutable
@Table(name = "grupo_poder")
public class GrupoPoderJpaEntity {

    @Id
    private UUID id;

    @Column(nullable = false, length = 20)
    private String cuenta;

    @Column(name = "rut_empresa", nullable = false, length = 12)
    private String rutEmpresa;

    @Column(nullable = false, length = 80)
    private String nombre;

    @Column(nullable = false, length = 10)
    private String tipo;

    @JdbcTypeCode(SqlTypes.NUMERIC)
    @Column(name = "monto_limite", nullable = false, precision = 15)
    private long montoLimite;

    @Column(nullable = false)
    private boolean vigente;

    @OneToMany
    @JoinColumn(name = "grupo_id", insertable = false, updatable = false)
    private List<GrupoMiembroJpaEntity> miembros = new ArrayList<>();

    protected GrupoPoderJpaEntity() {}

    public UUID getId() { return id; }
    public String getCuenta() { return cuenta; }
    public String getRutEmpresa() { return rutEmpresa; }
    public String getNombre() { return nombre; }
    public String getTipo() { return tipo; }
    public long getMontoLimite() { return montoLimite; }
    public boolean isVigente() { return vigente; }
    public List<GrupoMiembroJpaEntity> getMiembros() { return miembros; }
}
