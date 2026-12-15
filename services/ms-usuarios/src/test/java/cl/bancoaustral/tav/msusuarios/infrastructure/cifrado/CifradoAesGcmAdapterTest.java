package cl.bancoaustral.tav.msusuarios.infrastructure.cifrado;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msusuarios.domain.SemillaIlegibleException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CifradoAesGcmAdapterTest {

    static final String CLAVE = Base64.getEncoder()
            .encodeToString("0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII));
    static final String OTRA_CLAVE = Base64.getEncoder()
            .encodeToString("fedcba9876543210fedcba9876543210".getBytes(StandardCharsets.US_ASCII));
    static final byte[] SEMILLA = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    final CifradoAesGcmAdapter cifrado = new CifradoAesGcmAdapter(CLAVE);
    final UUID carla = UUID.randomUUID();

    @Test
    void idaYVuelta() {
        byte[] cifrada = cifrado.cifrar(SEMILLA, carla);

        assertThat(cifrado.descifrar(cifrada, carla)).isEqualTo(SEMILLA);
        assertThat(cifrada).hasSize(12 + 20 + 16);
    }

    @Test
    void elIvEsAleatorioYNoContieneLaSemillaEnClaro() {
        byte[] a = cifrado.cifrar(SEMILLA, carla);
        byte[] b = cifrado.cifrar(SEMILLA, carla);

        assertThat(a).isNotEqualTo(b);
        assertThat(new String(a, StandardCharsets.ISO_8859_1)).doesNotContain("12345678901234567890");
    }

    @Test
    void otroUsuarioNoDescifra() {
        byte[] cifrada = cifrado.cifrar(SEMILLA, carla);

        assertThatThrownBy(() -> cifrado.descifrar(cifrada, UUID.randomUUID()))
                .isInstanceOf(SemillaIlegibleException.class);
    }

    @Test
    void otraClaveNoDescifra() {
        byte[] cifrada = cifrado.cifrar(SEMILLA, carla);

        assertThatThrownBy(() -> new CifradoAesGcmAdapter(OTRA_CLAVE).descifrar(cifrada, carla))
                .isInstanceOf(SemillaIlegibleException.class);
    }

    @Test
    void textoAlteradoCortoOVacioEsIlegible() {
        byte[] cifrada = cifrado.cifrar(SEMILLA, carla);
        byte[] alterada = cifrada.clone();
        alterada[15] ^= 1;

        assertThatThrownBy(() -> cifrado.descifrar(alterada, carla)).isInstanceOf(SemillaIlegibleException.class);
        assertThatThrownBy(() -> cifrado.descifrar(Arrays.copyOf(cifrada, 27), carla))
                .isInstanceOf(SemillaIlegibleException.class);
        assertThatThrownBy(() -> cifrado.descifrar(Arrays.copyOf(cifrada, 30), carla))
                .isInstanceOf(SemillaIlegibleException.class);
        assertThatThrownBy(() -> cifrado.descifrar(new byte[0], carla)).isInstanceOf(SemillaIlegibleException.class);
        assertThatThrownBy(() -> cifrado.descifrar(null, carla)).isInstanceOf(SemillaIlegibleException.class);
    }

    @Test
    void recortaEspaciosYSaltosDeLinea() {
        var conCrlf = new CifradoAesGcmAdapter("  " + CLAVE + "\r\n");

        assertThat(conCrlf.descifrar(cifrado.cifrar(SEMILLA, carla), carla)).isEqualTo(SEMILLA);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "no-es-base64!!", "MTIz"})
    void claveAusenteOInvalidaImpideArrancarSinMostrarla(String clave) {
        assertThatThrownBy(() -> new CifradoAesGcmAdapter(clave))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TOTP_CIPHER_KEY");
    }

    @Test
    void claveDe31O33BytesImpideArrancar() {
        String de31 = Base64.getEncoder().encodeToString(new byte[31]);
        String de33 = Base64.getEncoder().encodeToString(new byte[33]);

        assertThatThrownBy(() -> new CifradoAesGcmAdapter(de31))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining(de31);
        assertThatThrownBy(() -> new CifradoAesGcmAdapter(de33))
                .isInstanceOf(IllegalStateException.class).hasMessageNotContaining(de33);
    }
}
