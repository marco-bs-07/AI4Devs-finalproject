package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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

    /** Bandeja de liberación (HU-05): saldo y bloqueo de cada cuenta, por número. */
    @Override
    public List<SaldoCuenta> saldosDe(Rut rutTitular) {
        return llamada.get("/cuentas?rutTitular={rut}", new Object[] {rutTitular.valor()}, r -> {
            if (r.estado() != 200 || r.cuerpo() == null || !r.cuerpo().isArray()) {
                throw llamada.inesperada(r);
            }
            List<SaldoCuenta> saldos = new ArrayList<>();
            for (JsonNode cuenta : r.cuerpo()) {
                JsonNode saldo = cuenta.path("saldo");
                if (!cuenta.path("numero").isTextual() || !saldo.canConvertToLong() || !saldo.isIntegralNumber()
                        || !cuenta.path("estado").isTextual()) {
                    throw llamada.inesperada(r);
                }
                saldos.add(new SaldoCuenta(cuenta.get("numero").asText(), saldo.asLong(),
                        "BLOQUEADA".equals(cuenta.get("estado").asText())));
            }
            saldos.sort(java.util.Comparator.comparing(SaldoCuenta::cuenta));
            return saldos;
        });
    }
}
