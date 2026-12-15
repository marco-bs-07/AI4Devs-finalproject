package cl.bancoaustral.tav.simfirmaspoderes.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.JwtInterno;
import cl.bancoaustral.tav.simfirmaspoderes.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;

/** T14 de la spec HU-12b: las 2 rutas exigen JWT interno de usuario; el token de servicio no vale (ADR-0003). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SeguridadPoderesIT extends BasePostgresIT {

    static final String EVALUACION =
            "{\"cuenta\":\"0011223344\",\"monto\":1,\"rutFirmante\":\"13579246-2\",\"firmantesPrevios\":[]}";

    String token(String tipo) {
        return switch (tipo) {
            case "ninguno" -> null;
            // Emitido hace más que la vigencia + la tolerancia de tav-comun: vencido sea cual sea la vigencia.
            case "vencido" -> new JwtInterno(SECRETO, Clock.fixed(Instant.now()
                    .minus(JwtInterno.VIGENCIA).minus(JwtInterno.TOLERANCIA_RELOJ).minus(Duration.ofMinutes(1)),
                    ZoneId.of("UTC"))).firmar(carla());
            case "otra-firma" -> new JwtInterno("otro-secreto-de-32-bytes-o-mas-para-test", Clock.systemUTC())
                    .firmar(carla());
            case "servicio" -> jwt.firmarDeServicio();
            default -> throw new IllegalArgumentException(tipo);
        };
    }

    @ParameterizedTest(name = "{0} {1} con token {2} → {3}")
    @CsvSource({
            "POST, /poderes/evaluar-firma,      ninguno,    401, TOKEN_INTERNO_INVALIDO",
            "POST, /poderes/evaluar-firma,      vencido,    401, TOKEN_INTERNO_INVALIDO",
            "POST, /poderes/evaluar-firma,      otra-firma, 401, TOKEN_INTERNO_INVALIDO",
            "POST, /poderes/evaluar-firma,      servicio,   403, ACCESO_DENEGADO",
            "GET,  /poderes/cuentas/0011223344, ninguno,    401, TOKEN_INTERNO_INVALIDO",
            "GET,  /poderes/cuentas/0011223344, vencido,    401, TOKEN_INTERNO_INVALIDO",
            "GET,  /poderes/cuentas/0011223344, otra-firma, 401, TOKEN_INTERNO_INVALIDO",
            "GET,  /poderes/cuentas/0011223344, servicio,   403, ACCESO_DENEGADO",
    })
    void sinTokenDeUsuarioValidoNoSeAtiende(String metodo, String ruta, String tipo, int status, String codigo) {
        var r = metodo.equals("GET") ? get(ruta, token(tipo), JsonNode.class)
                : post(ruta, EVALUACION, token(tipo), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(status);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo(codigo);
    }
}
