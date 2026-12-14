package cl.bancoaustral.tav.comun.seguridad;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Firma y verificación del JWT interno BFF → microservicios (HS256, iss=tav-bff, aud=tav-servicios,
 * vida 60 s, tolerancia de reloj 5 s). La verificación es explícita para no depender de los valores por
 * defecto de la librería (Nimbus tolera 60 s de desfase).
 */
public final class JwtInterno {

    public static final String EMISOR = "tav-bff";
    public static final String AUDIENCIA = "tav-servicios";
    public static final Duration VIGENCIA = Duration.ofSeconds(60);
    public static final Duration TOLERANCIA_RELOJ = Duration.ofSeconds(5);
    public static final int LONGITUD_MINIMA_SECRETO = 32;

    private final byte[] secreto;
    private final Clock clock;

    public JwtInterno(String secreto, Clock clock) {
        if (secreto == null || secreto.getBytes(StandardCharsets.UTF_8).length < LONGITUD_MINIMA_SECRETO) {
            throw new IllegalStateException("JWT_INTERNO_SECRET debe tener al menos "
                    + LONGITUD_MINIMA_SECRETO + " bytes");
        }
        this.secreto = secreto.getBytes(StandardCharsets.UTF_8);
        this.clock = clock;
    }

    /** Verifica firma, algoritmo, emisor, audiencia y expiración, y extrae el contexto. */
    public TokenInternoVerificado verificar(String token) {
        SignedJWT jwt;
        JWTClaimsSet claims;
        try {
            jwt = SignedJWT.parse(token);
            if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())) {
                throw new TokenInternoInvalidoException("algoritmo no permitido");
            }
            if (!jwt.verify(new MACVerifier(secreto))) {
                throw new TokenInternoInvalidoException("firma inválida");
            }
            claims = jwt.getJWTClaimsSet();
        } catch (ParseException | JOSEException e) {
            throw new TokenInternoInvalidoException("token mal formado");
        }

        if (!EMISOR.equals(claims.getIssuer())) {
            throw new TokenInternoInvalidoException("emisor inválido");
        }
        if (claims.getAudience() == null || !claims.getAudience().contains(AUDIENCIA)) {
            throw new TokenInternoInvalidoException("audiencia inválida");
        }
        Date exp = claims.getExpirationTime();
        if (exp == null) {
            throw new TokenInternoInvalidoException("sin expiración");
        }
        if (Instant.now(clock).isAfter(exp.toInstant().plus(TOLERANCIA_RELOJ))) {
            throw new TokenInternoInvalidoException("token expirado");
        }
        // Vida máxima: un token con exp lejano (p. ej. firmado con un secreto filtrado) no se acepta
        if (exp.toInstant().isAfter(Instant.now(clock).plus(VIGENCIA).plus(TOLERANCIA_RELOJ))) {
            throw new TokenInternoInvalidoException("vigencia excesiva");
        }
        String sujeto = claims.getSubject();
        if (sujeto == null || sujeto.isBlank()) {
            throw new TokenInternoInvalidoException("sin sujeto");
        }
        if (TokenInternoVerificado.SUJETO_SERVICIO.equals(sujeto)) {
            return new TokenInternoVerificado(sujeto, Optional.empty());
        }
        return new TokenInternoVerificado(sujeto, Optional.of(contexto(sujeto, claims)));
    }

    private static ContextoUsuario contexto(String sujeto, JWTClaimsSet claims) {
        try {
            String rut = claims.getStringClaim("rut");
            if (rut == null) {
                throw new TokenInternoInvalidoException("token de usuario sin rut");
            }
            String empresa = claims.getStringClaim("empresaId");
            List<String> funcionalidades = claims.getStringListClaim("funcionalidades");
            return new ContextoUsuario(
                    UUID.fromString(sujeto),
                    rut,
                    empresa == null ? null : UUID.fromString(empresa),
                    claims.getStringClaim("empresaRut"),
                    claims.getStringClaim("tipo"),
                    funcionalidades == null ? null : new HashSet<>(funcionalidades));
        } catch (ParseException | IllegalArgumentException e) {
            throw new TokenInternoInvalidoException("claims inválidos");
        }
    }

    /** Firma un token de usuario (lo usan los tests y, si hiciera falta, llamadas entre servicios). */
    public String firmar(ContextoUsuario contexto) {
        JWTClaimsSet.Builder claims = base(contexto.usuarioId().toString())
                .claim("rut", contexto.rut())
                .claim("funcionalidades", List.copyOf(contexto.funcionalidades()));
        if (contexto.empresaId() != null) {
            claims.claim("empresaId", contexto.empresaId().toString());
        }
        if (contexto.empresaRut() != null) {
            claims.claim("empresaRut", contexto.empresaRut());
        }
        if (contexto.tipo() != null) {
            claims.claim("tipo", contexto.tipo());
        }
        return firmar(claims.build());
    }

    /** Firma un token de servicio (sub=bff, sin usuario). */
    public String firmarDeServicio() {
        return firmar(base(TokenInternoVerificado.SUJETO_SERVICIO).build());
    }

    private JWTClaimsSet.Builder base(String sujeto) {
        Instant ahora = Instant.now(clock);
        return new JWTClaimsSet.Builder()
                .issuer(EMISOR)
                .audience(AUDIENCIA)
                .subject(sujeto)
                .issueTime(Date.from(ahora))
                .expirationTime(Date.from(ahora.plus(VIGENCIA)));
    }

    private String firmar(JWTClaimsSet claims) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner(secreto));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("No se pudo firmar el JWT interno", e);
        }
    }
}
