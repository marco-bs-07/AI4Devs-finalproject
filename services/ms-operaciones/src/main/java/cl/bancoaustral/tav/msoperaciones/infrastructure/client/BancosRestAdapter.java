package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.msoperaciones.application.port.out.BancoConsultado;
import cl.bancoaustral.tav.msoperaciones.application.port.out.BancosPort;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;

/**
 * ms-bancos: GET /bancos/{codigo} → {codigo, nombre, rut, vigente, servicios: [{servicio, habilitado}]}, también si
 * el banco no está vigente; 404 BANCO_NO_ENCONTRADO si no existe (readme §2.2).
 */
public class BancosRestAdapter implements BancosPort {

    static final String LBTR = "LBTR";

    private final LlamadaRemota llamada;

    public BancosRestAdapter(LlamadaRemota llamada) {
        this.llamada = llamada;
    }

    @Override
    public Optional<BancoConsultado> consultar(String codigo) {
        return llamada.get("/bancos/{codigo}", new Object[] {codigo}, r -> {
            if (r.estado() == 404) {
                return Optional.empty();
            }
            JsonNode b = r.cuerpo();
            if (r.estado() != 200 || b == null || !b.path("nombre").isTextual() || b.path("nombre").asText().isBlank()
                    || !b.path("vigente").isBoolean() || !b.path("servicios").isArray()) {
                throw llamada.inesperada(r);
            }
            boolean lbtr = false;
            for (JsonNode s : b.get("servicios")) {
                if (LBTR.equals(s.path("servicio").asText()) && s.path("habilitado").asBoolean(false)) {
                    lbtr = true;
                }
            }
            return Optional.of(new BancoConsultado(codigo, b.get("nombre").asText(), b.get("vigente").booleanValue(),
                    lbtr));
        });
    }
}
