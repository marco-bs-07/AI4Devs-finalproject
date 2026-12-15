package cl.bancoaustral.tav.msusuarios.infrastructure.cifrado;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GeneradorSemillaAleatoriaTest {

    final GeneradorSemillaAleatoria generador = new GeneradorSemillaAleatoria();

    @Test
    void generaSemillasDe20BytesDistintasYNoNulas() {
        byte[] a = generador.nueva();
        byte[] b = generador.nueva();

        assertThat(a).hasSize(20).isNotEqualTo(b).isNotEqualTo(new byte[20]);
        assertThat(b).hasSize(20).isNotEqualTo(new byte[20]);
    }
}
