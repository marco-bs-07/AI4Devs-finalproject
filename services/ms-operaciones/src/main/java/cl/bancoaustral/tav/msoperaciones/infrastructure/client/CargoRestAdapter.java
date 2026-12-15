package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CargoPort;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * sim-core-cuentas: {@code POST /cargos} y {@code POST /cargos/{id}/reversa} (readme §2.2), con read timeout de 3 s.
 * Clasifica cada respuesta en un resultado cerrado (spec HU-05): solo los 200 con un resultado conocido y los 404/409
 * con su código son deterministas; todo lo demás después de enviar es incierto.
 */
public class CargoRestAdapter implements CargoPort {

    private static final Logger log = LoggerFactory.getLogger(CargoRestAdapter.class);

    private final LlamadaRemota llamada;

    public CargoRestAdapter(LlamadaRemota llamada) {
        this.llamada = llamada;
    }

    @Override
    public ResultadoCargo cargar(UUID idOperacion, String cuenta, long monto) {
        var cuerpo = Map.of("idOperacion", idOperacion.toString(), "cuenta", cuenta, "monto", monto);
        try {
            return llamada.post("/cargos", cuerpo, r -> clasificar(idOperacion, cuenta, r));
        } catch (PeticionNoEnviadaException e) {
            return ResultadoCargo.NO_ENVIADO;
        } catch (ServicioNoDisponibleException e) {
            log.warn("Cargo de la operación {} en la cuenta {} sin respuesta: resultado incierto", idOperacion,
                    enmascarar(cuenta));
            return ResultadoCargo.INCIERTO;
        }
    }

    private ResultadoCargo clasificar(UUID idOperacion, String cuenta, LlamadaRemota.Respuesta r) {
        String codigo = r.cuerpo() == null ? "" : r.cuerpo().path("codigo").asText("");
        ResultadoCargo resultado = switch (r.estado()) {
            case 200 -> switch (r.cuerpo() == null ? "" : r.cuerpo().path("resultado").asText("")) {
                case "OK" -> ResultadoCargo.OK;
                case "SALDO_INSUFICIENTE" -> ResultadoCargo.SALDO_INSUFICIENTE;
                case "CUENTA_BLOQUEADA" -> ResultadoCargo.CUENTA_BLOQUEADA;
                default -> ResultadoCargo.INCIERTO;
            };
            case 404 -> "CUENTA_NO_ENCONTRADA".equals(codigo) ? ResultadoCargo.CUENTA_NO_ENCONTRADA
                    : ResultadoCargo.INCIERTO;
            case 409 -> switch (codigo) {
                case "CARGO_REVERSADO" -> ResultadoCargo.YA_REVERSADO;
                case "CARGO_INCONSISTENTE" -> ResultadoCargo.INCONSISTENTE;
                default -> ResultadoCargo.INCIERTO;
            };
            default -> ResultadoCargo.INCIERTO;
        };
        if (resultado == ResultadoCargo.INCIERTO) {
            log.warn("Cargo de la operación {} en la cuenta {}: respuesta {} fuera del contrato, resultado incierto",
                    idOperacion, enmascarar(cuenta), r.estado());
        }
        return resultado;
    }

    @Override
    public ResultadoReversa reversar(UUID idOperacion) {
        return llamada.post("/cargos/{id}/reversa".replace("{id}", idOperacion.toString()), Map.of(), r -> {
            JsonNode resultado = r.cuerpo() == null ? null : r.cuerpo().path("resultado");
            if (r.estado() == 200 && resultado != null) {
                switch (resultado.asText("")) {
                    case "REVERSADA" -> {
                        return ResultadoReversa.REVERSADA;
                    }
                    case "NO_APLICA" -> {
                        return ResultadoReversa.NO_APLICA;
                    }
                    default -> { }
                }
            }
            throw llamada.inesperada(r);
        });
    }

    /** Nunca se registra la cuenta completa (CLAUDE.md): {@code ****3344}. */
    static String enmascarar(String cuenta) {
        return cuenta == null || cuenta.length() <= 4 ? "****" : "****" + cuenta.substring(cuenta.length() - 4);
    }
}
