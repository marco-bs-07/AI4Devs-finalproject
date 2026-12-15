package cl.bancoaustral.tav.msusuarios.infrastructure.cifrado;

import cl.bancoaustral.tav.msusuarios.application.port.out.CifradoPort;
import cl.bancoaustral.tav.msusuarios.domain.SemillaIlegibleException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM para las semillas TOTP (readme §2.5). Formato: IV (12 bytes) || texto cifrado || tag (16 bytes).
 * El id del usuario va como AAD: una semilla copiada a otro usuario no se descifra.
 */
@Component
public class CifradoAesGcmAdapter implements CifradoPort {

    static final int LARGO_CLAVE = 32;
    static final int LARGO_IV = 12;
    static final int BITS_TAG = 128;
    private static final String ALGORITMO = "AES/GCM/NoPadding";

    private final SecretKey clave;
    private final SecureRandom aleatorio = new SecureRandom();

    public CifradoAesGcmAdapter(@Value("${tav.totp.clave-cifrado:}") String claveBase64) {
        this.clave = new SecretKeySpec(decodificar(claveBase64), "AES");
    }

    /** El mensaje de error nunca incluye la clave. */
    private static byte[] decodificar(String claveBase64) {
        String limpia = claveBase64 == null ? "" : claveBase64.strip();
        if (limpia.isEmpty()) {
            throw new IllegalStateException("Falta TOTP_CIPHER_KEY (32 bytes en base64): ./scripts/generar-env.sh");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(limpia);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("TOTP_CIPHER_KEY no es base64 válido");
        }
        if (bytes.length != LARGO_CLAVE) {
            throw new IllegalStateException("TOTP_CIPHER_KEY debe medir " + LARGO_CLAVE + " bytes (mide "
                    + bytes.length + ")");
        }
        return bytes;
    }

    @Override
    public byte[] cifrar(byte[] claro, UUID usuarioId) {
        byte[] iv = new byte[LARGO_IV];
        aleatorio.nextBytes(iv);
        try {
            Cipher cifrador = Cipher.getInstance(ALGORITMO);
            cifrador.init(Cipher.ENCRYPT_MODE, clave, new GCMParameterSpec(BITS_TAG, iv));
            cifrador.updateAAD(aad(usuarioId));
            byte[] cuerpo = cifrador.doFinal(claro);
            return ByteBuffer.allocate(iv.length + cuerpo.length).put(iv).put(cuerpo).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("No se pudo cifrar la semilla", e);
        }
    }

    @Override
    public byte[] descifrar(byte[] cifrado, UUID usuarioId) {
        if (cifrado == null || cifrado.length < LARGO_IV + BITS_TAG / 8) {
            throw new SemillaIlegibleException();
        }
        try {
            Cipher descifrador = Cipher.getInstance(ALGORITMO);
            descifrador.init(Cipher.DECRYPT_MODE, clave, new GCMParameterSpec(BITS_TAG, cifrado, 0, LARGO_IV));
            descifrador.updateAAD(aad(usuarioId));
            return descifrador.doFinal(cifrado, LARGO_IV, cifrado.length - LARGO_IV);
        } catch (GeneralSecurityException e) {
            // AEADBadTagException: otra clave, otro usuario o datos alterados
            throw new SemillaIlegibleException();
        }
    }

    private static byte[] aad(UUID usuarioId) {
        return usuarioId.toString().getBytes(StandardCharsets.US_ASCII);
    }
}
