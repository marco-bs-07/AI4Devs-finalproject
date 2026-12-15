package cl.bancoaustral.tav.msusuarios.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class TotpTest {

    /** Semilla SHA-1 del apéndice B de la RFC 6238. */
    static final byte[] SEMILLA = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    /** Vectores de la RFC 6238 (8 dígitos) truncados a los 6 últimos, que es el mismo módulo 10^6. */
    @ParameterizedTest
    @CsvSource({
        "59, 287082",
        "1111111109, 081804",
        "1111111111, 050471",
        "1234567890, 005924",
        "2000000000, 279037",
        "20000000000, 353130"
    })
    void codigoCoincideConLosVectoresDeLaRfc6238(long segundos, String esperado) {
        assertThat(Totp.codigo(SEMILLA, Totp.paso(Instant.ofEpochSecond(segundos)))).isEqualTo(esperado);
    }

    @Test
    void elCodigoConservaLosCerosALaIzquierda() {
        assertThat(Totp.codigo(SEMILLA, Totp.paso(Instant.ofEpochSecond(1234567890)))).hasSize(6).startsWith("00");
    }

    @ParameterizedTest
    @CsvSource({"0, 30", "1, 29", "29, 1", "30, 30", "59, 1"})
    void segundosRestantesVanDe30A1(long segundos, int esperado) {
        assertThat(Totp.segundosRestantes(Instant.ofEpochSecond(segundos))).isEqualTo(esperado);
    }

    @Test
    void aceptaElCodigoDelPasoActualYDevuelveElPaso() {
        Instant ahora = Instant.ofEpochSecond(1111111111);
        long paso = Totp.paso(ahora);

        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso), ahora, null)).contains(paso);
    }

    @Test
    void aceptaUnPasoAntesYUnoDespues() {
        Instant ahora = Instant.ofEpochSecond(1111111111);
        long paso = Totp.paso(ahora);

        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso - 1), ahora, null)).contains(paso - 1);
        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso + 1), ahora, null)).contains(paso + 1);
    }

    @Test
    void rechazaDosPasosFueraDeLaVentana() {
        Instant ahora = Instant.ofEpochSecond(1111111111);
        long paso = Totp.paso(ahora);

        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso - 2), ahora, null)).isEmpty();
        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso + 2), ahora, null)).isEmpty();
    }

    @Test
    void antirreplayRechazaUnPasoYaUsadoOAnterior() {
        Instant ahora = Instant.ofEpochSecond(1111111111);
        long paso = Totp.paso(ahora);
        String codigo = Totp.codigo(SEMILLA, paso);

        assertThat(Totp.validar(SEMILLA, codigo, ahora, paso)).isEmpty();
        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso - 1), ahora, paso - 1)).isEmpty();
        assertThat(Totp.validar(SEMILLA, codigo, ahora, paso - 1)).contains(paso);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12345", "1234567", "abcdef", " 81804", "081 804", "０８１８０４"})
    void rechazaFormatosInvalidos(String codigo) {
        assertThat(Totp.validar(SEMILLA, codigo, Instant.ofEpochSecond(1111111111), null)).isEmpty();
    }

    @Test
    void otraSemillaNoValida() {
        Instant ahora = Instant.ofEpochSecond(1111111111);
        String codigo = Totp.codigo(SEMILLA, Totp.paso(ahora));
        byte[] otra = "otra-semilla-de-20-b".getBytes(StandardCharsets.US_ASCII);

        assertThat(Totp.validar(otra, codigo, ahora, null)).isEmpty();
    }

    @Test
    void segundosRestantesConMilisegundosSiempreEntre1Y30() {
        assertThat(Totp.segundosRestantes(Instant.ofEpochSecond(29, 999_000_000))).isEqualTo(1);
        assertThat(Totp.segundosRestantes(Instant.ofEpochSecond(30, 1_000_000))).isEqualTo(30);
    }

    @Test
    void pasoMayorQue2Elevado31() {
        Instant lejano = Instant.ofEpochSecond(30L * (1L << 32));
        long paso = Totp.paso(lejano);

        assertThat(paso).isGreaterThan(Integer.MAX_VALUE);
        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso), lejano, null)).contains(paso);
    }

    @Test
    void usarTYDespuesTMenosUnoEsInvalidoYTMasUnoValido() {
        Instant ahora = Instant.ofEpochSecond(1111111111);
        long paso = Totp.paso(ahora);

        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso - 1), ahora, paso)).isEmpty();
        assertThat(Totp.validar(SEMILLA, Totp.codigo(SEMILLA, paso + 1), ahora, paso)).contains(paso + 1);
    }
}
