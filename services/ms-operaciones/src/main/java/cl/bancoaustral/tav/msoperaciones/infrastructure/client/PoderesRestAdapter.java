package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.msoperaciones.application.port.out.PoderesPort;
import cl.bancoaustral.tav.msoperaciones.domain.EvaluacionPoderes;
import cl.bancoaustral.tav.msoperaciones.domain.ResultadoEvaluacion;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/**
 * sim-firmas-poderes: POST /poderes/evaluar-firma {cuenta, monto, rutFirmante, firmantesPrevios} →
 * 200 {resultado, grupo} (readme §2.2). Todo lo demás (otro estado, resultado desconocido, firma aceptada sin grupo)
 * queda fuera del contrato y se trata como servicio no disponible: nunca se acepta una firma dudosa.
 */
public class PoderesRestAdapter implements PoderesPort {

    record EvaluarFirmaRequest(String cuenta, long monto, String rutFirmante, List<String> firmantesPrevios) {}

    private final LlamadaRemota llamada;

    public PoderesRestAdapter(LlamadaRemota llamada) {
        this.llamada = llamada;
    }

    @Override
    public EvaluacionPoderes evaluarFirma(String cuenta, long monto, Rut rutFirmante, List<Rut> firmantesPrevios) {
        var cuerpo = new EvaluarFirmaRequest(cuenta, monto, rutFirmante.valor(),
                firmantesPrevios.stream().map(Rut::valor).toList());
        return llamada.post("/poderes/evaluar-firma", cuerpo, r -> {
            if (r.estado() != 200 || r.cuerpo() == null || !r.cuerpo().path("resultado").isTextual()) {
                throw llamada.inesperada(r);
            }
            ResultadoEvaluacion resultado;
            try {
                resultado = ResultadoEvaluacion.valueOf(r.cuerpo().get("resultado").asText());
            } catch (IllegalArgumentException e) {
                throw llamada.inesperada(r);
            }
            JsonNode grupo = r.cuerpo().path("grupo");
            String nombre = grupo.isTextual() && !grupo.asText().isBlank() ? grupo.asText() : null;
            if (resultado.aceptada() && nombre == null) {
                throw llamada.inesperada(r);
            }
            return new EvaluacionPoderes(resultado, nombre);
        });
    }
}
