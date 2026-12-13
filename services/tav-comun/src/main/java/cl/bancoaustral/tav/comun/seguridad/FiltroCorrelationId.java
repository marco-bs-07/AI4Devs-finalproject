package cl.bancoaustral.tav.comun.seguridad;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lleva el X-Correlation-Id que propaga el BFF al MDC ("correlationId") durante la petición y lo devuelve en la
 * respuesta. Si falta o no es válido, genera uno. Va antes del filtro del JWT interno para que sus rechazos
 * también queden trazados.
 */
public class FiltroCorrelationId extends OncePerRequestFilter {

    public static final String CABECERA = "X-Correlation-Id";
    public static final String CLAVE_MDC = "correlationId";
    private static final Pattern FORMATO_VALIDO = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String entrante = request.getHeader(CABECERA);
        String id = entrante != null && FORMATO_VALIDO.matcher(entrante).matches()
                ? entrante : UUID.randomUUID().toString();
        MDC.put(CLAVE_MDC, id);
        response.setHeader(CABECERA, id);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(CLAVE_MDC);
        }
    }
}
