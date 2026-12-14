package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.CannotCreateTransactionException;

class ManejadorErroresOperacionesTest {

    @Test
    void sinConexionALaBaseEs503ServicioNoDisponible() {
        var r = new ManejadorErroresOperaciones()
                .servicio(new CannotCreateTransactionException("Could not open JPA EntityManager"));
        assertThat(r.getStatusCode().value()).isEqualTo(503);
        assertThat(r.getBody().getProperties()).containsEntry("codigo", "SERVICIO_NO_DISPONIBLE");
        assertThat(r.getBody().getDetail()).doesNotContain("EntityManager");
    }
}
