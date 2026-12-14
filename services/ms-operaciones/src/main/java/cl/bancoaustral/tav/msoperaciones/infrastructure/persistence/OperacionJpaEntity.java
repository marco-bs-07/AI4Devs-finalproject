package cl.bancoaustral.tav.msoperaciones.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Tabla operaciones.operacion (readme §3.2). El número lo genera la base de datos (IDENTITY desde 1000). */
@Entity
@Table(name = "operacion")
public class OperacionJpaEntity {

    @Id
    private UUID id;

    @Generated
    @Column(insertable = false, updatable = false)
    private Long numero;

    @Column(name = "empresa_id", nullable = false)
    private UUID empresaId;

    @Column(name = "rut_empresa", nullable = false, length = 12)
    private String rutEmpresa;

    @Column(name = "cuenta_cargo", nullable = false, length = 20)
    private String cuentaCargo;

    @Column(name = "rut_beneficiario", nullable = false, length = 12)
    private String rutBeneficiario;

    @Column(name = "nombre_beneficiario", nullable = false, length = 120)
    private String nombreBeneficiario;

    @Column(name = "banco_abono_codigo", nullable = false, length = 3)
    private String bancoAbonoCodigo;

    @Column(name = "banco_abono_nombre", nullable = false, length = 120)
    private String bancoAbonoNombre;

    @Column(name = "cuenta_abono", nullable = false, length = 20)
    private String cuentaAbono;

    @JdbcTypeCode(SqlTypes.NUMERIC)
    @Column(nullable = false, precision = 15)
    private long monto;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String moneda;

    @Column(name = "fecha_curse", nullable = false)
    private LocalDate fechaCurse;

    @Column(length = 100)
    private String glosa;

    @Column(nullable = false, length = 15)
    private String estado;

    @Column(name = "estado_cargo", nullable = false, length = 12)
    private String estadoCargo;

    @Column(name = "grupo_firma_completa", length = 80)
    private String grupoFirmaCompleta;

    @Column(name = "motivo_rechazo", length = 30)
    private String motivoRechazo;

    @Column(name = "usuario_registro_id", nullable = false)
    private UUID usuarioRegistroId;

    @Column(name = "usuario_liberacion_id")
    private UUID usuarioLiberacionId;

    @Column(name = "liberada_en")
    private Instant liberadaEn;

    @Column(name = "creado_en", nullable = false)
    private Instant creadoEn;

    @Column(name = "actualizado_en", nullable = false)
    private Instant actualizadoEn;

    @Version
    @Column(nullable = false)
    private Integer version;

    protected OperacionJpaEntity() {
    }

    OperacionJpaEntity(UUID id, UUID empresaId, String rutEmpresa, String cuentaCargo, String rutBeneficiario,
            String nombreBeneficiario, String bancoAbonoCodigo, String bancoAbonoNombre, String cuentaAbono,
            long monto, String moneda, LocalDate fechaCurse, String glosa, String estado, String estadoCargo,
            UUID usuarioRegistroId, Instant creadoEn, Instant actualizadoEn) {
        this.id = id;
        this.empresaId = empresaId;
        this.rutEmpresa = rutEmpresa;
        this.cuentaCargo = cuentaCargo;
        this.rutBeneficiario = rutBeneficiario;
        this.nombreBeneficiario = nombreBeneficiario;
        this.bancoAbonoCodigo = bancoAbonoCodigo;
        this.bancoAbonoNombre = bancoAbonoNombre;
        this.cuentaAbono = cuentaAbono;
        this.monto = monto;
        this.moneda = moneda;
        this.fechaCurse = fechaCurse;
        this.glosa = glosa;
        this.estado = estado;
        this.estadoCargo = estadoCargo;
        this.usuarioRegistroId = usuarioRegistroId;
        this.creadoEn = creadoEn;
        this.actualizadoEn = actualizadoEn;
    }

    public UUID getId() { return id; }
    public Long getNumero() { return numero; }
    public Integer getVersion() { return version; }
}
