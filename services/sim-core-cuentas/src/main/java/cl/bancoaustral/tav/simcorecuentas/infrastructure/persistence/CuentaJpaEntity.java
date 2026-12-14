package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Version;

@Entity
@Table(name = "cuenta")
public class CuentaJpaEntity {

    @Id
    @Column(length = 20)
    private String numero;

    @Column(name = "rut_titular", nullable = false, length = 12)
    private String rutTitular;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String moneda;

    @JdbcTypeCode(SqlTypes.NUMERIC)
    @Column(nullable = false, precision = 15)
    private long saldo;

    @Column(nullable = false, length = 10)
    private String estado;

    @Column(name = "simular_timeout", nullable = false)
    private boolean simularTimeout;

    /** Red de seguridad: los cargos ya serializan con SELECT … FOR UPDATE (spec HU-12a). */
    @Version
    private int version;

    protected CuentaJpaEntity() {
    }

    public String getNumero() { return numero; }
    public String getRutTitular() { return rutTitular; }
    public String getMoneda() { return moneda; }
    public long getSaldo() { return saldo; }
    public String getEstado() { return estado; }
    public boolean isSimularTimeout() { return simularTimeout; }

    void setSaldo(long saldo) {
        this.saldo = saldo;
    }
}
