package cl.bancoaustral.tav.msbancos.infrastructure.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "banco")
public class BancoJpaEntity {

    @Id
    @Column(length = 3)
    private String codigo;

    @Column(nullable = false, length = 120)
    private String nombre;

    @Column(nullable = false, length = 12, unique = true)
    private String rut;

    @Column(nullable = false)
    private boolean vigente;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "banco_servicio", joinColumns = @JoinColumn(name = "banco_codigo"))
    private Set<BancoServicioEmbeddable> servicios = new HashSet<>();

    protected BancoJpaEntity() {
    }

    public String getCodigo() { return codigo; }
    public String getNombre() { return nombre; }
    public String getRut() { return rut; }
    public boolean isVigente() { return vigente; }
    public Set<BancoServicioEmbeddable> getServicios() { return servicios; }
}
