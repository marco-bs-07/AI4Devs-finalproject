package cl.bancoaustral.tav.comun.seguridad;

import cl.bancoaustral.tav.comun.errores.Problemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Exige un JWT interno válido en todas las rutas, salvo los health checks (coincidencia exacta).
 * Deja el resultado en el atributo {@link #ATRIBUTO} de la petición.
 */
public class FiltroJwtInterno extends OncePerRequestFilter {

    public static final String ATRIBUTO = FiltroJwtInterno.class.getName() + ".token";
    static final Set<String> RUTAS_PUBLICAS =
            Set.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness");

    private final JwtInterno jwtInterno;
    private final ObjectMapper json;

    public FiltroJwtInterno(JwtInterno jwtInterno, ObjectMapper json) {
        this.jwtInterno = jwtInterno;
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return RUTAS_PUBLICAS.contains(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String cabecera = request.getHeader("Authorization");
        // RFC 7235: el esquema "Bearer" no distingue mayúsculas
        if (cabecera == null || !cabecera.toLowerCase(Locale.ROOT).startsWith("bearer ")) {
            rechazar(response, "Falta el token interno");
            return;
        }
        try {
            request.setAttribute(ATRIBUTO, jwtInterno.verificar(cabecera.substring(7).trim()));
        } catch (TokenInternoInvalidoException e) {
            rechazar(response, "Token interno inválido");
            return;
        }
        chain.doFilter(request, response);
    }

    private void rechazar(HttpServletResponse response, String detalle) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        // Mapa explícito: no depende de la configuración de Jackson para ProblemDetail
        var problema = Problemas.crear(HttpStatus.UNAUTHORIZED, "TOKEN_INTERNO_INVALIDO", "No autorizado",
                detalle, List.of());
        var cuerpo = new LinkedHashMap<String, Object>();
        cuerpo.put("type", problema.getType().toString());
        cuerpo.put("title", problema.getTitle());
        cuerpo.put("status", problema.getStatus());
        cuerpo.put("detail", problema.getDetail());
        cuerpo.put("codigo", "TOKEN_INTERNO_INVALIDO");
        json.writeValue(response.getOutputStream(), cuerpo);
    }
}
