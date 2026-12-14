package cl.bancoaustral.tav.comun.seguridad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.PlainHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class JwtInternoTest {

    static final String SECRETO = "secreto-de-pruebas-con-mas-de-32-bytes!!";
    static final Instant AHORA = Instant.parse("2026-12-14T15:00:00Z");
    static final Clock RELOJ = Clock.fixed(AHORA, ZoneOffset.UTC);
    static final UUID ANA = UUID.fromString("a0000000-0000-4000-8000-000000000001");

    final JwtInterno jwt = new JwtInterno(SECRETO, RELOJ);

    static ContextoUsuario contextoAna() {
        return new ContextoUsuario(ANA, "12345678-5", null, null, null, Set.of());
    }

    /** Firma un token arbitrario con HS256 (para construir casos inválidos). */
    static String firmarCon(String secreto, UnaryOperator<JWTClaimsSet.Builder> ajuste) throws Exception {
        var claims = new JWTClaimsSet.Builder()
                .issuer(JwtInterno.EMISOR).audience(JwtInterno.AUDIENCIA).subject(ANA.toString())
                .claim("rut", "12345678-5")
                .expirationTime(Date.from(AHORA.plusSeconds(60)));
        var firmado = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), ajuste.apply(claims).build());
        firmado.sign(new MACSigner(secreto.getBytes(StandardCharsets.UTF_8)));
        return firmado.serialize();
    }

    @Test
    void tokenDeUsuarioValidoEntregaElContexto() {
        var ctx = new ContextoUsuario(ANA, "12345678-5", UUID.randomUUID(), "76123456-0", "DELEGADO",
                Set.of("REGISTRAR"));

        var verificado = jwt.verificar(jwt.firmar(ctx));

        assertThat(verificado.esDeServicio()).isFalse();
        assertThat(verificado.contexto()).contains(ctx);
    }

    @Test
    void elRutDeLaEmpresaActivaViajaEnElToken() {
        var ctx = new ContextoUsuario(ANA, "12345678-5", UUID.randomUUID(), "76123456-0", "DELEGADO",
                Set.of("REGISTRAR"));

        var contexto = jwt.verificar(jwt.firmar(ctx)).contexto().orElseThrow();

        assertThat(contexto.empresaRut()).isEqualTo("76123456-0");
        assertThat(contexto.tieneEmpresaActiva()).isTrue();
    }

    @Test
    void sinEmpresaRutNoHayEmpresaActiva() {
        var sinRut = new ContextoUsuario(ANA, "12345678-5", UUID.randomUUID(), null, "DELEGADO", Set.of());
        var sinId = new ContextoUsuario(ANA, "12345678-5", null, "76123456-0", "DELEGADO", Set.of());

        assertThat(jwt.verificar(jwt.firmar(sinRut)).contexto().orElseThrow().tieneEmpresaActiva()).isFalse();
        assertThat(sinId.tieneEmpresaActiva()).isFalse();
        assertThat(contextoAna().tieneEmpresaActiva()).isFalse();
    }

    @Test
    void tokenDeServicioNoTraeContexto() {
        var verificado = jwt.verificar(jwt.firmarDeServicio());

        assertThat(verificado.esDeServicio()).isTrue();
        assertThat(verificado.sujeto()).isEqualTo("bff");
    }

    @Test
    void rechazaFirmaConOtraClave() throws Exception {
        String token = firmarCon("otra-clave-distinta-tambien-de-32-bytes!!", c -> c);
        assertThatThrownBy(() -> jwt.verificar(token)).isInstanceOf(TokenInternoInvalidoException.class);
    }

    @Test
    void rechazaAlgNone() {
        var claims = new JWTClaimsSet.Builder().issuer(JwtInterno.EMISOR).audience(JwtInterno.AUDIENCIA)
                .subject(ANA.toString()).claim("rut", "12345678-5")
                .expirationTime(Date.from(AHORA.plusSeconds(60))).build();
        String token = new PlainJWT(new PlainHeader(), claims).serialize();

        assertThatThrownBy(() -> jwt.verificar(token)).isInstanceOf(TokenInternoInvalidoException.class);
    }

    @Test
    void rechazaOtroAlgoritmoHmac() throws Exception {
        var claims = new JWTClaimsSet.Builder().issuer(JwtInterno.EMISOR).audience(JwtInterno.AUDIENCIA)
                .subject(ANA.toString()).claim("rut", "12345678-5")
                .expirationTime(Date.from(AHORA.plusSeconds(60))).build();
        var hs512 = new SignedJWT(new JWSHeader(JWSAlgorithm.HS512), claims);
        hs512.sign(new MACSigner((SECRETO + SECRETO).getBytes(StandardCharsets.UTF_8)));

        assertThatThrownBy(() -> jwt.verificar(hs512.serialize())).isInstanceOf(TokenInternoInvalidoException.class);
    }

    @Test
    void rechazaEmisorAudienciaYExpiracionIncorrectos() throws Exception {
        String otroEmisor = firmarCon(SECRETO, c -> c.issuer("otro"));
        String otraAudiencia = firmarCon(SECRETO, c -> c.audience("otra"));
        String sinExp = firmarCon(SECRETO, c -> c.expirationTime(null));
        String sinSub = firmarCon(SECRETO, c -> c.subject(null));
        String sinRut = firmarCon(SECRETO, c -> c.claim("rut", null));
        String subNoUuid = firmarCon(SECRETO, c -> c.subject("no-es-uuid"));

        for (String token : new String[] {otroEmisor, otraAudiencia, sinExp, sinSub, sinRut, subNoUuid}) {
            assertThatThrownBy(() -> jwt.verificar(token)).isInstanceOf(TokenInternoInvalidoException.class);
        }
    }

    @Test
    void toleraCincoSegundosDeDesfaseYNoMas() throws Exception {
        String expiradoHace4s = firmarCon(SECRETO, c -> c.expirationTime(Date.from(AHORA.minusSeconds(4))));
        String expiradoHace6s = firmarCon(SECRETO, c -> c.expirationTime(Date.from(AHORA.minusSeconds(6))));
        String expiradoHace61s = firmarCon(SECRETO, c -> c.expirationTime(Date.from(AHORA.minusSeconds(61))));

        assertThat(jwt.verificar(expiradoHace4s).esDeServicio()).isFalse();
        assertThatThrownBy(() -> jwt.verificar(expiradoHace6s)).isInstanceOf(TokenInternoInvalidoException.class);
        assertThatThrownBy(() -> jwt.verificar(expiradoHace61s)).isInstanceOf(TokenInternoInvalidoException.class);
    }

    @Test
    void rechazaTokensConVigenciaMayorA60SegundosMasTolerancia() throws Exception {
        String justo = firmarCon(SECRETO, c -> c.expirationTime(Date.from(AHORA.plusSeconds(65))));
        String excesivo = firmarCon(SECRETO, c -> c.expirationTime(Date.from(AHORA.plusSeconds(66))));
        String unAnio = firmarCon(SECRETO, c -> c.expirationTime(Date.from(AHORA.plusSeconds(365L * 24 * 3600))));

        assertThat(jwt.verificar(justo).esDeServicio()).isFalse();
        assertThatThrownBy(() -> jwt.verificar(excesivo)).isInstanceOf(TokenInternoInvalidoException.class);
        assertThatThrownBy(() -> jwt.verificar(unAnio)).isInstanceOf(TokenInternoInvalidoException.class);
    }

    @Test
    void elTokenFirmadoVence60SegundosDespues() {
        String token = jwt.firmar(contextoAna());
        var masTarde = new JwtInterno(SECRETO, Clock.fixed(AHORA.plusSeconds(66), ZoneOffset.UTC));

        assertThatThrownBy(() -> masTarde.verificar(token)).isInstanceOf(TokenInternoInvalidoException.class);
    }

    @Test
    void rechazaBasuraYSecretoCorto() {
        assertThatThrownBy(() -> jwt.verificar("no.es.un-jwt")).isInstanceOf(TokenInternoInvalidoException.class);
        assertThatThrownBy(() -> new JwtInterno("corto", RELOJ)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtInterno("", RELOJ)).isInstanceOf(IllegalStateException.class);
    }
}
