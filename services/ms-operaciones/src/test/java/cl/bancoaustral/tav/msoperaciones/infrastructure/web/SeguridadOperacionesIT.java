package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.ContextoUsuario;
import cl.bancoaustral.tav.msoperaciones.BaseOperacionesIT;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/** Seguridad del registro (spec HU-03, T6): JWT interno, RN-07 en el servicio, empresa activa y RN-22. */
class SeguridadOperacionesIT extends BaseOperacionesIT {

    private void assertRechazo(ResponseEntity<String> r, int estado, String codigo) {
        assertThat(r.getStatusCode().value()).as(r.getBody()).isEqualTo(estado);
        assertThat(r.getBody()).contains("\"codigo\":\"" + codigo + "\"");
        assertThat(operaciones()).isZero();
        SERVICIOS.verify(0, getRequestedFor(urlPathMatching(".*")));
    }

    @Test
    void sinTokenEs401() {
        assertRechazo(registrar(feliz(), null), 401, "TOKEN_INTERNO_INVALIDO");
    }

    @Test
    void tokenFirmadoConOtroSecretoEs401() {
        var otro = new cl.bancoaustral.tav.comun.seguridad.JwtInterno("otro-secreto-de-32-bytes-o-mas-para-test", clock);
        assertRechazo(registrar(feliz(), otro.firmar(ana())), 401, "TOKEN_INTERNO_INVALIDO");
    }

    @Test
    void tokenDeServicioEs403AccesoDenegado() {
        assertRechazo(registrar(feliz(), jwt.firmarDeServicio()), 403, "ACCESO_DENEGADO");
    }

    @Test
    void brunoSinRegistrarEs403SinFuncionalidadRN07() {
        assertRechazo(registrar(feliz(), token(bruno())), 403, "SIN_FUNCIONALIDAD");
    }

    @Test
    void sinFuncionalidadEs403AunqueElCuerpoEsteMalFormado() {
        assertRechazo(registrar("{malo", token(bruno())), 403, "SIN_FUNCIONALIDAD");
    }

    @Test
    void elenaEnLosRoblesNoPuedeRegistrar() {
        assertRechazo(registrar(feliz(), token(elenaEnLosRobles())), 403, "SIN_FUNCIONALIDAD");
    }

    @Test
    void contextoSinEmpresaActivaEs403() {
        var sinEmpresa = new ContextoUsuario(ANA, "12345678-5", null, null, null, Set.of("REGISTRAR"));
        var sinRut = new ContextoUsuario(ANA, "12345678-5", LOS_ROBLES, null, "DELEGADO", Set.of("REGISTRAR"));
        var rutMalo = new ContextoUsuario(ANA, "12345678-5", LOS_ROBLES, "76123456-9", "DELEGADO", Set.of("REGISTRAR"));

        assertRechazo(registrar(feliz(), token(sinEmpresa)), 403, "ACCESO_DENEGADO");
        assertRechazo(registrar(feliz(), token(sinRut)), 403, "ACCESO_DENEGADO");
        assertRechazo(registrar(feliz(), token(rutMalo)), 403, "ACCESO_DENEGADO");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void noSeEditaNiSeBorraRN22(String metodo) {
        var r = llamar(HttpMethod.valueOf(metodo), feliz(), token(ana()), null);
        assertThat(r.getStatusCode().value()).isEqualTo(405);
    }

    /** HU-07: la ruta de la anulación también exige el JWT interno de un usuario con empresa activa. */
    @Test
    void anulacionSinTokenEs401YConTokenDeServicioEs403() {
        java.util.UUID op = operacion(1L);
        String ruta = "/operaciones/" + op + "/anulacion";

        var sinToken = enviar(HttpMethod.POST, ruta, null, null);
        var deServicio = enviar(HttpMethod.POST, ruta, null, jwt.firmarDeServicio());

        assertThat(sinToken.getStatusCode().value()).isEqualTo(401);
        assertThat(sinToken.getBody()).contains("\"codigo\":\"TOKEN_INTERNO_INVALIDO\"");
        assertThat(deServicio.getStatusCode().value()).isEqualTo(403);
        assertThat(deServicio.getBody()).contains("\"codigo\":\"ACCESO_DENEGADO\"");
        assertThat(jdbc.queryForObject("select estado from operacion where id = ?", String.class, op))
                .isEqualTo("REGISTRADA");
    }
}
