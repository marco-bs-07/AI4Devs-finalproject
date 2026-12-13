package cl.bancoaustral.tav.comun.errores;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** T8 (HU-11): errores de parámetros con su campo, nunca 500 ni errores[] vacío. */
class ManejadorErroresComunTest {

    enum Color { ROJO, AZUL }

    @RestController
    static class Prueba {
        @GetMapping("/rango")
        String rango(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                     @RequestParam Color color) {
            return desde + " " + color;
        }

        @GetMapping("/dias/{fecha}")
        String dia(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha) {
            return fecha.toString();
        }
    }

    MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.standaloneSetup(new Prueba())
                .setControllerAdvice(new ManejadorErroresComun())
                .build();
    }

    @Test
    void parametroAusenteEsObligatorio() throws Exception {
        mvc.perform(get("/rango").param("color", "ROJO"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.codigo").value("SOLICITUD_INVALIDA"))
                .andExpect(jsonPath("$.errores[0].campo").value("desde"))
                .andExpect(jsonPath("$.errores[0].codigo").value("OBLIGATORIO"));
    }

    @Test
    void parametroVacioEsObligatorio() throws Exception {
        mvc.perform(get("/rango").param("desde", "").param("color", "ROJO"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo").value("desde"))
                .andExpect(jsonPath("$.errores[0].codigo").value("OBLIGATORIO"));
    }

    @Test
    void fechaInexistenteOMalFormadaEsValorInvalido() throws Exception {
        for (String fecha : new String[] {"2026-02-30", "2026-9-18", "18-09-2026", "2026-09-18T00:00:00"}) {
            mvc.perform(get("/rango").param("desde", fecha).param("color", "ROJO"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errores[0].campo").value("desde"))
                    .andExpect(jsonPath("$.errores[0].codigo").value("VALOR_INVALIDO"));
        }
    }

    @Test
    void enumDesconocidoEsValorInvalido() throws Exception {
        mvc.perform(get("/rango").param("desde", "2026-09-18").param("color", "VERDE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo").value("color"))
                .andExpect(jsonPath("$.errores[0].codigo").value("VALOR_INVALIDO"));
    }

    @Test
    void pathVariableInvalidaEsValorInvalido() throws Exception {
        mvc.perform(get("/dias/no-es-fecha"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errores[0].campo").value("fecha"))
                .andExpect(jsonPath("$.errores[0].codigo").value("VALOR_INVALIDO"));
    }
}
