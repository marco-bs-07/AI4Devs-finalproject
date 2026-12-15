package cl.bancoaustral.tav.msoperaciones.infrastructure.config;

import cl.bancoaustral.tav.msoperaciones.application.port.out.BancosPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CalendarioPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.BancosRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.CuentasRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.FeriadosRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.LlamadaRemota;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.PoderesRestAdapter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Clientes REST con timeout explícito: connect 1 s y read 2 s (readme §2.1, services/CLAUDE.md). */
@Configuration
public class ClientesRestConfig {

    private final Duration conexion;
    private final Duration lectura;
    private final ObjectMapper json;

    public ClientesRestConfig(@Value("${tav.servicios.timeout-conexion:1s}") Duration conexion,
            @Value("${tav.servicios.timeout-lectura:2s}") Duration lectura, ObjectMapper json) {
        this.conexion = conexion;
        this.lectura = lectura;
        this.json = json;
    }

    @Bean
    CalendarioPort calendarioPort(@Value("${tav.servicios.feriados.url}") String url) {
        return new FeriadosRestAdapter(llamada("ms-feriados", url));
    }

    @Bean
    BancosPort bancosPort(@Value("${tav.servicios.bancos.url}") String url) {
        return new BancosRestAdapter(llamada("ms-bancos", url));
    }

    @Bean
    CuentasPort cuentasPort(@Value("${tav.servicios.core.url}") String url) {
        return new CuentasRestAdapter(llamada("sim-core-cuentas", url));
    }

    @Bean
    PoderesPort poderesPort(@Value("${tav.servicios.poderes.url}") String url) {
        return new PoderesRestAdapter(llamada("sim-firmas-poderes", url));
    }

    private LlamadaRemota llamada(String servicio, String url) {
        var fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(conexion);
        fabrica.setReadTimeout(lectura);
        return new LlamadaRemota(servicio, RestClient.builder().baseUrl(url).requestFactory(fabrica).build(), json);
    }
}
