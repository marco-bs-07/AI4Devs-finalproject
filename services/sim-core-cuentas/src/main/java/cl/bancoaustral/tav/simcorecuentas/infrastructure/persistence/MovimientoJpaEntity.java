package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "movimiento")
public class MovimientoJpaEntity {

    @Id
    private UUID id;

    @Column(name = "cuenta_numero", nullable = false, length = 20)
    private String cuentaNumero;

    @Column(name = "id_operacion", nullable = false)
    private UUID idOperacion;

    @Column(nullable = false, length = 8)
    private String tipo;

    @JdbcTypeCode(SqlTypes.NUMERIC)
    @Column(nullable = false, precision = 15)
    private long monto;

    @JdbcTypeCode(SqlTypes.NUMERIC)
    @Column(name = "saldo_resultante", nullable = false, precision = 15)
    private long saldoResultante;

    @Column(name = "creado_en", nullable = false)
    private Instant creadoEn;

    protected MovimientoJpaEntity() {
    }

    MovimientoJpaEntity(UUID id, String cuentaNumero, UUID idOperacion, String tipo, long monto,
            long saldoResultante, Instant creadoEn) {
        this.id = id;
        this.cuentaNumero = cuentaNumero;
        this.idOperacion = idOperacion;
        this.tipo = tipo;
        this.monto = monto;
        this.saldoResultante = saldoResultante;
        this.creadoEn = creadoEn;
    }

    public UUID getId() { return id; }
    public String getCuentaNumero() { return cuentaNumero; }
    public UUID getIdOperacion() { return idOperacion; }
    public String getTipo() { return tipo; }
    public long getMonto() { return monto; }
    public long getSaldoResultante() { return saldoResultante; }
    public Instant getCreadoEn() { return creadoEn; }
}
