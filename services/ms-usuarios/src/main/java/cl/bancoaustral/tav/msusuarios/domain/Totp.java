package cl.bancoaustral.tav.msusuarios.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * TOTP RFC 6238 (HMAC-SHA1, 6 dígitos, pasos de 30 s, ventana ±1; readme §2.5). Solo JDK: el dominio no depende de
 * librerías (spec HU-10).
 */
public final class Totp {

    public static final int DIGITOS = 6;
    public static final long PERIODO_SEGUNDOS = 30;
    public static final int VENTANA = 1;

    private static final Pattern FORMATO = Pattern.compile("^[0-9]{6}$");
    private static final int MODULO = 1_000_000;

    private Totp() {}

    public static long paso(Instant instante) {
        return Math.floorDiv(instante.getEpochSecond(), PERIODO_SEGUNDOS);
    }

    /** Segundos que le quedan al código vigente: de 30 (inicio del paso) a 1 (último segundo). */
    public static int segundosRestantes(Instant instante) {
        return (int) (PERIODO_SEGUNDOS - Math.floorMod(instante.getEpochSecond(), PERIODO_SEGUNDOS));
    }

    /** Código de 6 dígitos del paso, con ceros a la izquierda (RFC 4226 §5.3, truncamiento dinámico). */
    public static String codigo(byte[] semilla, long paso) {
        byte[] hmac;
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(semilla, "HmacSHA1"));
            hmac = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(paso).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA1 no disponible", e);
        }
        int desplazamiento = hmac[hmac.length - 1] & 0x0f;
        int binario = ((hmac[desplazamiento] & 0x7f) << 24)
                | ((hmac[desplazamiento + 1] & 0xff) << 16)
                | ((hmac[desplazamiento + 2] & 0xff) << 8)
                | (hmac[desplazamiento + 3] & 0xff);
        return String.format("%06d", binario % MODULO);
    }

    /**
     * Valida un código con ventana ±1 y antirreplay: el paso aceptado debe ser estrictamente mayor que el último
     * usado (RN-15). Devuelve el paso aceptado, que el llamador debe registrar.
     */
    public static Optional<Long> validar(byte[] semilla, String codigo, Instant ahora, Long ultimoPasoUsado) {
        if (codigo == null || !FORMATO.matcher(codigo).matches()) {
            return Optional.empty();
        }
        byte[] recibido = codigo.getBytes(StandardCharsets.US_ASCII);
        long actual = paso(ahora);
        Optional<Long> aceptado = Optional.empty();
        // Se recorren todos los pasos de la ventana (tiempo constante respecto a cuál coincide).
        for (long p = actual - VENTANA; p <= actual + VENTANA; p++) {
            boolean coincide = MessageDigest.isEqual(codigo(semilla, p).getBytes(StandardCharsets.US_ASCII), recibido);
            boolean noUsado = ultimoPasoUsado == null || p > ultimoPasoUsado;
            if (coincide && noUsado && aceptado.isEmpty()) {
                aceptado = Optional.of(p);
            }
        }
        return aceptado;
    }
}
