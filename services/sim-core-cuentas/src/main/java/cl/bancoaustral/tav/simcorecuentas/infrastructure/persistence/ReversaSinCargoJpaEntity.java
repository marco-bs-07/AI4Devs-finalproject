package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Reversa que llegó antes que cualquier cargo de la operación (marca para rechazar un cargo posterior). */
@Entity
@Table(name = "reversa_sin_cargo")
public class ReversaSinCargoJpaEntity {

    @Id
    @Column(name = "id_operacion")
    private UUID idOperacion;

    @Column(name = "creado_en", nullable = false)
    private Instant creadoEn;

    protected ReversaSinCargoJpaEntity() {
    }

    ReversaSinCargoJpaEntity(UUID idOperacion, Instant creadoEn) {
        this.idOperacion = idOperacion;
        this.creadoEn = creadoEn;
    }
}
