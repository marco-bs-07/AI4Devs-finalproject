package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.comun.seguridad.FiltroCorrelationId;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * GET o POST a otro servicio propagando el JWT interno del usuario y el X-Correlation-Id de la petición en curso
 * (services/CLAUDE.md). Los timeouts, errores de conexión y respuestas ilegibles se traducen a
 * {@link ServicioNoDisponibleException}: el dominio no ve excepciones HTTP. Si se sabe que la petición no llegó a
 * salir (conexión rechazada, timeout de conexión, sin ruta, host que no resuelve) se lanza la subclase
 * {@link PeticionNoEnviadaException}: el cargo del core la distingue de un resultado incierto (HU-05).
 */
public final class LlamadaRemota {

    private static final Logger log = LoggerFactory.getLogger(LlamadaRemota.class);

    /** Respuesta ya leída: estado HTTP y cuerpo JSON (nulo si no lo hay o no es JSON). */
    public record Respuesta(int estado, JsonNode cuerpo) {}

    private final String servicio;
    private final RestClient cliente;
    private final ObjectMapper json;

    public LlamadaRemota(String servicio, RestClient cliente, ObjectMapper json) {
        this.servicio = servicio;
        this.cliente = cliente;
        this.json = json;
    }

    public <T> T get(String uri, Object[] variables, Function<Respuesta, T> interpretar) {
        return llamar(() -> cliente.get().uri(uri, variables).headers(this::propagar), interpretar);
    }

    /** POST con cuerpo JSON (HU-04: sim-firmas-poderes). */
    public <T> T post(String uri, Object cuerpo, Function<Respuesta, T> interpretar) {
        return llamar(() -> cliente.post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(cuerpo)
                .headers(this::propagar), interpretar);
    }

    private <T> T llamar(java.util.function.Supplier<RestClient.RequestHeadersSpec<?>> peticion,
            Function<Respuesta, T> interpretar) {
        Respuesta respuesta;
        try {
            respuesta = peticion.get().exchange((req, res) -> {
                JsonNode cuerpo;
                try {
                    cuerpo = json.readTree(res.getBody());
                } catch (IOException e) {
                    cuerpo = null;
                }
                return new Respuesta(res.getStatusCode().value(), cuerpo);
            });
        } catch (RestClientException e) {
            if (noSalio(e)) {
                log.warn("{} no se pudo contactar: {}", servicio, causaRaiz(e).getClass().getSimpleName());
                throw new PeticionNoEnviadaException(servicio);
            }
            log.warn("{} no respondió: {}", servicio, e.getClass().getSimpleName());
            throw new ServicioNoDisponibleException(servicio);
        }
        return interpretar.apply(respuesta);
    }

    /**
     * La conexión no se estableció. Un timeout de lectura o una conexión cortada después de enviar no cuentan: el
     * otro lado pudo haber procesado la petición. El JDK distingue el timeout de conexión solo por el mensaje.
     */
    static boolean noSalio(Throwable e) {
        Throwable raiz = causaRaiz(e);
        if (raiz instanceof ConnectException || raiz instanceof NoRouteToHostException
                || raiz instanceof UnknownHostException) {
            return true;
        }
        return raiz instanceof SocketTimeoutException && raiz.getMessage() != null
                && raiz.getMessage().toLowerCase(Locale.ROOT).contains("connect");
    }

    private static Throwable causaRaiz(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t;
    }

    /** Respuesta no esperada por el contrato: se registra (sin el cuerpo) y se trata como servicio caído. */
    public ServicioNoDisponibleException inesperada(Respuesta respuesta) {
        log.warn("{} respondió {} fuera del contrato", servicio, respuesta.estado());
        return new ServicioNoDisponibleException(servicio);
    }

    private void propagar(HttpHeaders cabeceras) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes atributos) {
            HttpServletRequest peticion = atributos.getRequest();
            String autorizacion = peticion.getHeader(HttpHeaders.AUTHORIZATION);
            if (autorizacion != null) {
                cabeceras.set(HttpHeaders.AUTHORIZATION, autorizacion);
            }
        }
        String correlationId = MDC.get(FiltroCorrelationId.CLAVE_MDC);
        if (correlationId != null) {
            cabeceras.set(FiltroCorrelationId.CABECERA, correlationId);
        }
    }

    public String servicio() {
        return servicio;
    }
}
