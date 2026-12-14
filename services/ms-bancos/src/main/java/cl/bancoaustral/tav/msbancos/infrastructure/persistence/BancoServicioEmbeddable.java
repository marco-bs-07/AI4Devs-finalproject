package cl.bancoaustral.tav.msbancos.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class BancoServicioEmbeddable {

    @Column(name = "servicio", nullable = false, length = 10)
    private String servicio;

    @Column(name = "habilitado", nullable = false)
    private boolean habilitado;

    protected BancoServicioEmbeddable() {
    }

    public String getServicio() { return servicio; }
    public boolean isHabilitado() { return habilitado; }
}
