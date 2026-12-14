package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import cl.bancoaustral.tav.comun.seguridad.JwtInterno;
import cl.bancoaustral.tav.simcorecuentas.BasePostgresIT;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;

/** T13 de la spec HU-12a: las 4 rutas exigen JWT interno de usuario; el token de servicio no vale (ADR-0003). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SeguridadCoreIT extends BasePostgresIT {

    static final UUID ID = UUID.fromString("c0000000-0000-4000-8000-000000000001");

    String token(String tipo) {
        return switch (tipo) {
            case "ninguno" -> null;
            case "vencido" -> new JwtInterno(SECRETO,
                    Clock.fixed(Instant.now().minus(Duration.ofMinutes(10)), ZoneId.of("UTC"))).firmar(ana());
            case "otra-firma" -> new JwtInterno("otro-secreto-de-32-bytes-o-mas-para-test", Clock.systemUTC())
                    .firmar(ana());
            case "servicio" -> jwt.firmarDeServicio();
            default -> throw new IllegalArgumentException(tipo);
        };
    }

    @ParameterizedTest(name = "{0} {1} con token {2} → {3}")
    @CsvSource({
            "GET,  /cuentas?rutTitular=76123456-0, ninguno,    401, TOKEN_INTERNO_INVALIDO",
            "GET,  /cuentas?rutTitular=76123456-0, vencido,    401, TOKEN_INTERNO_INVALIDO",
            "GET,  /cuentas?rutTitular=76123456-0, otra-firma, 401, TOKEN_INTERNO_INVALIDO",
            "GET,  /cuentas?rutTitular=76123456-0, servicio,   403, ACCESO_DENEGADO",
            "POST, /cargos,                        ninguno,    401, TOKEN_INTERNO_INVALIDO",
            "POST, /cargos,                        vencido,    401, TOKEN_INTERNO_INVALIDO",
            "POST, /cargos,                        servicio,   403, ACCESO_DENEGADO",
            "GET,  /cargos/c0000000-0000-4000-8000-000000000001, otra-firma, 401, TOKEN_INTERNO_INVALIDO",
            "GET,  /cargos/c0000000-0000-4000-8000-000000000001, servicio,   403, ACCESO_DENEGADO",
            "POST, /cargos/c0000000-0000-4000-8000-000000000001/reversa, ninguno,  401, TOKEN_INTERNO_INVALIDO",
            "POST, /cargos/c0000000-0000-4000-8000-000000000001/reversa, servicio, 403, ACCESO_DENEGADO",
    })
    void sinTokenDeUsuarioValidoNoSeAtiende(String metodo, String ruta, String tipo, int status, String codigo) {
        String cuerpo = metodo.equals("POST") && ruta.equals("/cargos") ? cargo(ID, "0011223344", 1) : null;
        var r = HttpMethod.valueOf(metodo) == HttpMethod.GET ? get(ruta, token(tipo), JsonNode.class)
                : post(ruta, cuerpo, token(tipo), JsonNode.class);

        assertThat(r.getStatusCode().value()).isEqualTo(status);
        assertThat(r.getBody().get("codigo").asText()).isEqualTo(codigo);
        assertThat(saldo("0011223344")).isEqualTo(2_000_000_000L);
        assertThat(movimientos(ID)).isZero();
    }
}
