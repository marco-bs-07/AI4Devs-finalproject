package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.application.ResultadoLiberacionOperacion;
import cl.bancoaustral.tav.msoperaciones.application.ResultadoLoteLiberacion;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Respuesta del lote de liberación (spec HU-05, readme §4): resumen y un resultado por operación, en orden. */
public record LoteLiberacionResponse(LoteFirmaResponse.Resumen resumen, List<Resultado> resultados) {

    public record Resultado(UUID operacionId, Long numero, String resultado, String estado, String estadoCargo,
            LocalDate fechaCurse, String codigoError, String mensaje) {

        static Resultado de(ResultadoLiberacionOperacion r) {
            return new Resultado(r.operacionId(), r.numero(), r.resultado().name(),
                    r.estado() == null ? null : r.estado().name(),
                    r.estadoCargo() == null ? null : r.estadoCargo().name(), r.fechaCurse(),
                    r.codigoError() == null ? null : r.codigoError().name(), r.mensaje());
        }
    }

    static LoteLiberacionResponse de(ResultadoLoteLiberacion lote) {
        return new LoteLiberacionResponse(
                new LoteFirmaResponse.Resumen(lote.total(), lote.exitosas(), lote.rechazadas()),
                lote.resultados().stream().map(Resultado::de).toList());
    }
}
