package cl.bancoaustral.tav.msbancos.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** RN-06: un banco opera en un servicio si está vigente y habilitado en ese servicio. */
class BancoTest {

    @Test
    void operaSoloSiEstaVigenteYHabilitado() {
        var andino = new Banco("106", "Banco Andino", "97106000-K", true,
                Map.of(Servicio.LBTR, false, Servicio.TEF, true));
        var boreal = new Banco("107", "Banco Boreal", "97107000-5", false,
                Map.of(Servicio.LBTR, true, Servicio.TEF, true));
        var litoral = new Banco("104", "Banco Litoral", "97104000-9", true, Map.of(Servicio.LBTR, true));

        assertThat(andino.operaEn(Servicio.LBTR)).isFalse();
        assertThat(andino.operaEn(Servicio.TEF)).isTrue();
        assertThat(boreal.operaEn(Servicio.LBTR)).isFalse();
        assertThat(litoral.operaEn(Servicio.LBTR)).isTrue();
        assertThat(litoral.operaEn(Servicio.TEF)).isFalse();
    }

    @Test
    void lasHabilitacionesQuedanEnOrdenLbtrTefEInmutables() {
        var banco = new Banco("101", "Banco Austral", "97101000-2", true,
                Map.of(Servicio.TEF, true, Servicio.LBTR, true));

        assertThat(banco.habilitaciones().keySet()).containsExactly(Servicio.LBTR, Servicio.TEF);
        assertThat(new Banco("1", "x", "1-9", true, Map.of()).habilitaciones()).isEmpty();
    }
}
