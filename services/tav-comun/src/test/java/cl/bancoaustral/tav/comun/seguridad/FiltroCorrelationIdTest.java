package cl.bancoaustral.tav.comun.seguridad;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class FiltroCorrelationIdTest {

    final FiltroCorrelationId filtro = new FiltroCorrelationId();

    String idVistoDuranteLaPeticion(String entrante, MockHttpServletResponse respuesta) throws Exception {
        var peticion = new MockHttpServletRequest("GET", "/x");
        if (entrante != null) {
            peticion.addHeader("X-Correlation-Id", entrante);
        }
        String[] visto = new String[1];
        filtro.doFilter(peticion, respuesta, (req, res) -> visto[0] = MDC.get("correlationId"));
        return visto[0];
    }

    @Test
    void usaElIdDelBffEnElMdcYLoLimpiaAlTerminar() throws Exception {
        var respuesta = new MockHttpServletResponse();

        assertThat(idVistoDuranteLaPeticion("abc12345-bff", respuesta)).isEqualTo("abc12345-bff");
        assertThat(respuesta.getHeader("X-Correlation-Id")).isEqualTo("abc12345-bff");
        assertThat(MDC.get("correlationId")).isNull();
    }

    @Test
    void generaUnoSiFaltaOEsInvalido() throws Exception {
        assertThat(idVistoDuranteLaPeticion(null, new MockHttpServletResponse())).hasSize(36);
        assertThat(idVistoDuranteLaPeticion("x;\nrm", new MockHttpServletResponse())).hasSize(36);
    }
}
