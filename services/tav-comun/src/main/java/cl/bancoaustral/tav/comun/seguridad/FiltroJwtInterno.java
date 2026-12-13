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
 *
 * <p>El token de servicio del BFF ({@code sub=bff}, sin usuario) es <b>fail-closed</b>: solo se acepta en las
 * rutas declaradas en {@code tav.seguridad.jwt-interno.rutas-token-servicio} ("MÉTODO /ruta", coincidencia
 * exacta). En cualquier otra responde 403 {@code ACCESO_DENEGADO} (ADR-0003).
 */
public class FiltroJwtInterno extends OncePerRequestFilter {

    public static final String ATRIBUTO = FiltroJwtInterno.class.getName() + ".token";
    static final Set<String> RUTAS_PUBLICAS =
            Set.of("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness");

    private final JwtInterno jwtInterno;
    private final ObjectMapper json;
    private final Set<String> rutasTokenServicio;

    public FiltroJwtInterno(JwtInterno jwtInterno, ObjectMapper json, Set<String> rutasTokenServicio) {
        this.jwtInterno = jwtInterno;
        this.json = json;
        this.rutasTokenServicio = Set.copyOf(rutasTokenServicio);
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
        TokenInternoVerificado token;
        try {
            token = jwtInterno.verificar(cabecera.substring(7).trim());
        } catch (TokenInternoInvalidoException e) {
            rechazar(response, "Token interno inválido");
            return;
        }
        if (token.esDeServicio()
                && !rutasTokenServicio.contains(request.getMethod() + " " + request.getRequestURI())) {
            escribir(response, HttpStatus.FORBIDDEN, "ACCESO_DENEGADO", "Acceso denegado",
                    "Esta ruta exige un contexto de usuario");
            return;
        }
        request.setAttribute(ATRIBUTO, token);
        chain.doFilter(request, response);
    }

    private void rechazar(HttpServletResponse response, String detalle) throws IOException {
        escribir(response, HttpStatus.UNAUTHORIZED, "TOKEN_INTERNO_INVALIDO", "No autorizado", detalle);
    }

    private void escribir(HttpServletResponse response, HttpStatus estado, String codigo, String titulo,
                          String detalle) throws IOException {
        response.setStatus(estado.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        // Mapa explícito: no depende de la configuración de Jackson para ProblemDetail
        var problema = Problemas.crear(estado, codigo, titulo, detalle, List.of());
        var cuerpo = new LinkedHashMap<String, Object>();
        cuerpo.put("type", problema.getType().toString());
        cuerpo.put("title", problema.getTitle());
        cuerpo.put("status", problema.getStatus());
        cuerpo.put("detail", problema.getDetail());
        cuerpo.put("codigo", codigo);
        json.writeValue(response.getOutputStream(), cuerpo);
    }
}
