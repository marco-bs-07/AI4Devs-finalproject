package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.application.ResultadoFirmaOperacion;
import cl.bancoaustral.tav.msoperaciones.application.ResultadoLoteFirma;
import java.util.List;
import java.util.UUID;

/** Respuesta del lote de firma (readme §4, LoteFirmaResponse): resumen y un resultado por operación, en orden. */
public record LoteFirmaResponse(Resumen resumen, List<Resultado> resultados) {

    public record Resumen(int total, int exitosas, int rechazadas) {}

    public record Resultado(UUID operacionId, Long numero, String resultado, String estado, String grupo,
            String codigoError, String mensaje) {

        static Resultado de(ResultadoFirmaOperacion r) {
            return new Resultado(r.operacionId(), r.numero(), r.resultado().name(),
                    r.estado() == null ? null : r.estado().name(), r.grupo(),
                    r.codigoError() == null ? null : r.codigoError().name(), r.mensaje());
        }
    }

    static LoteFirmaResponse de(ResultadoLoteFirma lote) {
        return new LoteFirmaResponse(new Resumen(lote.total(), lote.exitosas(), lote.rechazadas()),
                lote.resultados().stream().map(Resultado::de).toList());
    }
}
