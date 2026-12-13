package cl.bancoaustral.tav.msusuarios.infrastructure.persistence;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Relación usuario-empresa con tipo y funcionalidades (usuario_empresa + usuario_empresa_funcionalidad). */
@Entity
@Table(name = "usuario_empresa")
public class UsuarioEmpresaJpaEntity {

    @Id
    private UUID id;

    @Column(name = "usuario_id", nullable = false)
    private UUID usuarioId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "empresa_id", nullable = false)
    private EmpresaJpaEntity empresa;

    @Column(nullable = false, length = 10)
    private String tipo;

    @Column(nullable = false)
    private boolean activo;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "usuario_empresa_funcionalidad",
            joinColumns = @JoinColumn(name = "usuario_empresa_id"))
    @Column(name = "funcionalidad_codigo", length = 20)
    private Set<String> funcionalidades = new HashSet<>();

    protected UsuarioEmpresaJpaEntity() {}

    public UUID getId() { return id; }
    public UUID getUsuarioId() { return usuarioId; }
    public EmpresaJpaEntity getEmpresa() { return empresa; }
    public String getTipo() { return tipo; }
    public boolean isActivo() { return activo; }
    public Set<String> getFuncionalidades() { return funcionalidades; }
}
