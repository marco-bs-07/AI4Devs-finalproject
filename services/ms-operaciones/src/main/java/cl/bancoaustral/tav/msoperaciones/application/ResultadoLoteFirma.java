package cl.bancoaustral.tav.msoperaciones.application;

import java.util.List;

/** Respuesta del lote: resumen y resultados en el orden del request. */
public record ResultadoLoteFirma(int total, int exitosas, int rechazadas, List<ResultadoFirmaOperacion> resultados) {

    public static ResultadoLoteFirma de(List<ResultadoFirmaOperacion> resultados) {
        int exitosas = (int) resultados.stream().filter(ResultadoFirmaOperacion::exitosa).count();
        return new ResultadoLoteFirma(resultados.size(), exitosas, resultados.size() - exitosas,
                List.copyOf(resultados));
    }
}
