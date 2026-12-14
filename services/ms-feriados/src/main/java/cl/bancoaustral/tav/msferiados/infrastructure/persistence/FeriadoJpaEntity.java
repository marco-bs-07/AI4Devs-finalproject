package cl.bancoaustral.tav.msferiados.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "feriado")
public class FeriadoJpaEntity {

    @Id
    private LocalDate fecha;

    @Column(nullable = false, length = 120)
    private String descripcion;

    @Column(nullable = false, length = 10)
    private String tipo;

    @Column(nullable = false)
    private boolean irrenunciable;

    protected FeriadoJpaEntity() {
    }

    public LocalDate getFecha() { return fecha; }
    public String getDescripcion() { return descripcion; }
    public String getTipo() { return tipo; }
    public boolean isIrrenunciable() { return irrenunciable; }
}
