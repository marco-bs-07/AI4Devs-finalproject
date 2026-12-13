package cl.bancoaustral.tav.comun.seguridad;

import cl.bancoaustral.tav.comun.errores.ManejadorErroresComun;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Se activa sola en cada servicio que depende de tav-comun (ADR-0003). El secreto se lee de
 * tav.seguridad.jwt-interno.secreto (variable JWT_INTERNO_SECRET); sin él, el servicio no arranca.
 */
@AutoConfiguration
@Import(ManejadorErroresComun.class)
public class SeguridadInternaAutoConfiguration {

    @Bean
    public JwtInterno jwtInterno(@Value("${tav.seguridad.jwt-interno.secreto:}") String secreto,
                                 ObjectProvider<Clock> clock) {
        return new JwtInterno(secreto, clock.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    public FilterRegistrationBean<FiltroCorrelationId> filtroCorrelationId() {
        var registro = new FilterRegistrationBean<>(new FiltroCorrelationId());
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE + 5);
        registro.addUrlPatterns("/*");
        return registro;
    }

    @Bean
    public FilterRegistrationBean<FiltroJwtInterno> filtroJwtInterno(
            JwtInterno jwtInterno, ObjectMapper json,
            @Value("${tav.seguridad.jwt-interno.rutas-token-servicio:}") Set<String> rutasTokenServicio) {
        var registro = new FilterRegistrationBean<>(new FiltroJwtInterno(jwtInterno, json, rutasTokenServicio));
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registro.addUrlPatterns("/*");
        return registro;
    }

    @Bean
    public WebMvcConfigurer contextoUsuarioWebMvc() {
        return new WebMvcConfigurer() {
            @Override
            public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
                resolvers.add(new ContextoUsuarioResolver());
            }
        };
    }
}
