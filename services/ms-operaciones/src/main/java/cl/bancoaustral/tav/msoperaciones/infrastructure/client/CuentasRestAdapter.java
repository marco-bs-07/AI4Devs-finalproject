package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Set;

/** sim-core-cuentas: GET /cuentas?rutTitular= → [{numero, moneda, saldo, estado}] (readme §2.2). */
public class CuentasRestAdapter implements CuentasPort {

    private final LlamadaRemota llamada;

    public CuentasRestAdapter(LlamadaRemota llamada) {
        this.llamada = llamada;
    }

    @Override
    public Set<String> cuentasDe(Rut rutTitular) {
        return llamada.get("/cuentas?rutTitular={rut}", new Object[] {rutTitular.valor()}, r -> {
            if (r.estado() != 200 || r.cuerpo() == null || !r.cuerpo().isArray()) {
                throw llamada.inesperada(r);
            }
            Set<String> numeros = new HashSet<>();
            for (JsonNode cuenta : r.cuerpo()) {
                if (!cuenta.path("numero").isTextual()) {
                    throw llamada.inesperada(r);
                }
                numeros.add(cuenta.get("numero").asText());
            }
            return numeros;
        });
    }
}
