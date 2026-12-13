package cl.bancoaustral.tav.msusuarios.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "empresa")
public class EmpresaJpaEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 12)
    private String rut;

    @Column(name = "razon_social", nullable = false, length = 160)
    private String razonSocial;

    @Column(nullable = false)
    private boolean activa;

    protected EmpresaJpaEntity() {}

    public UUID getId() { return id; }
    public String getRut() { return rut; }
    public String getRazonSocial() { return razonSocial; }
    public boolean isActiva() { return activa; }
}
