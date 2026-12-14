package cl.bancoaustral.tav.comun.seguridad;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.bancoaustral.tav.comun.errores.ManejadorErroresComun;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

class FiltroJwtInternoTest {

    @RestController
    static class Prueba {
        @GetMapping("/actuator/health")
        String health() { return "UP"; }

        @GetMapping("/actuator/healthx")
        String parecido() { return "no debería verse"; }

        @GetMapping("/actuator/info")
        String info() { return "no debería verse"; }

        @PostMapping("/publico-para-servicio")
        String servicio() { return "ok"; }

        @GetMapping("/requiere-usuario")
        String usuario(ContextoUsuario ctx) { return ctx.rut(); }
    }

    final JwtInterno jwt = new JwtInterno(JwtInternoTest.SECRETO, JwtInternoTest.RELOJ);
    MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.standaloneSetup(new Prueba())
                .addFilters(new FiltroJwtInterno(jwt, new ObjectMapper(), Set.of("POST /publico-para-servicio")))
                .setCustomArgumentResolvers(new ContextoUsuarioResolver())
                .setControllerAdvice(new ManejadorErroresComun())
                .build();
    }

    String tokenUsuario() {
        return jwt.firmar(new ContextoUsuario(JwtInternoTest.ANA, "12345678-5", UUID.randomUUID(), "76123456-0", "DELEGADO",
                Set.of("REGISTRAR")));
    }

    @Test
    void healthEsPublicoPorCoincidenciaExacta() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/healthx")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
    }

    @Test
    void variantesDeLaRutaDeHealthExigenToken() throws Exception {
        for (String ruta : new String[] {"/actuator/health/", "/actuator/health/../info", "/actuator/health;x",
                "/actuator/health-detalle", "/actuator/health/liveness/x"}) {
            var peticion = get("/x");
            peticion.with(r -> {
                r.setRequestURI(ruta);
                return r;
            });
            mvc.perform(peticion).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void sinTokenResponde401ProblemJson() throws Exception {
        mvc.perform(get("/requiere-usuario"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.codigo").value("TOKEN_INTERNO_INVALIDO"))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void tokenInvalidoOEsquemaDistintoResponde401() throws Exception {
        mvc.perform(get("/requiere-usuario").header("Authorization", "Bearer basura"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/requiere-usuario").header("Authorization", "Basic " + tokenUsuario()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenDeUsuarioEntregaElContexto() throws Exception {
        mvc.perform(get("/requiere-usuario").header("Authorization", "Bearer " + tokenUsuario()))
                .andExpect(status().isOk())
                .andExpect(content().string("12345678-5"));
    }

    @Test
    void elEsquemaBearerNoDistingueMayusculas() throws Exception {
        mvc.perform(get("/requiere-usuario").header("Authorization", "bearer " + tokenUsuario()))
                .andExpect(status().isOk());
    }

    @Test
    void tokenDeServicioSoloEnLasRutasDeclaradas() throws Exception {
        String servicio = "Bearer " + jwt.firmarDeServicio();

        mvc.perform(post("/publico-para-servicio").header("Authorization", servicio))
                .andExpect(status().isOk());
        // fail-closed: aunque el endpoint no exija ContextoUsuario, la ruta no está declarada
        mvc.perform(get("/actuator/info").header("Authorization", servicio))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
        mvc.perform(get("/requiere-usuario").header("Authorization", servicio))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("ACCESO_DENEGADO"));
    }

    @Test
    void tokenDeUsuarioTambienSirveEnRutasDeServicio() throws Exception {
        mvc.perform(post("/publico-para-servicio").header("Authorization", "Bearer " + tokenUsuario()))
                .andExpect(status().isOk());
    }
}
