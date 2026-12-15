package cl.bancoaustral.tav.msusuarios.infrastructure.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Perfil local sin demo: hay semillas (es local), pero el código vigente no se expone; validar sigue existiendo. */
@ActiveProfiles("local")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TotpSinPerfilDemoIT extends BaseTotpIT {

    @Test
    void actualNoExisteSinElPerfilDemo() {
        var r = actual(CARLA, tokenApoderado(CARLA));

        assertThat(r.getStatusCode().value()).isEqualTo(404);
        assertThat(r.getBody()).containsEntry("codigo", "RECURSO_NO_ENCONTRADO");
    }

    @Test
    void validarSigueExistiendoYHaySemillas() {
        assertThat(validar(CARLA, "123456", tokenApoderado(CARLA)).getStatusCode().value()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from usuario where totp_secreto_cifrado is not null",
                Integer.class)).isEqualTo(5);
    }
}
