package cl.bancoaustral.tav.msoperaciones.infrastructure.config;

import cl.bancoaustral.tav.msoperaciones.application.port.out.BancosPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CalendarioPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.BancosRestAdapter;
import cl.bancoaustral.tav.msoperaciones.infrastructure.client.CargoRestAdapter;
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

/**
 * Clientes REST con timeout explícito: connect 1 s y read 2 s; el cargo y la reversa en el core, read 3 s (readme
 * §2.2, services/CLAUDE.md).
 */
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

    /** Cargo y reversa (HU-05): read 3 s, más que el resto (el core forzado responde a los 5 s). */
    @Bean
    CargoPort cargoPort(@Value("${tav.servicios.core.url}") String url,
            @Value("${tav.servicios.core.timeout-lectura-cargo:3s}") Duration lecturaCargo) {
        return new CargoRestAdapter(llamada("sim-core-cuentas", url, lecturaCargo));
    }

    @Bean
    PoderesPort poderesPort(@Value("${tav.servicios.poderes.url}") String url) {
        return new PoderesRestAdapter(llamada("sim-firmas-poderes", url));
    }

    private LlamadaRemota llamada(String servicio, String url) {
        return llamada(servicio, url, lectura);
    }

    private LlamadaRemota llamada(String servicio, String url, Duration lecturaDelCliente) {
        var fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(conexion);
        fabrica.setReadTimeout(lecturaDelCliente);
        return new LlamadaRemota(servicio, RestClient.builder().baseUrl(url).requestFactory(fabrica).build(), json);
    }
}
