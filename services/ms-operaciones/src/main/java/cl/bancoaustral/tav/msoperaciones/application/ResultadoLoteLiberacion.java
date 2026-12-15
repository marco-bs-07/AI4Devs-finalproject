package cl.bancoaustral.tav.msoperaciones.application;

import java.util.List;

/** Respuesta del lote de liberación: resumen y resultados en el orden del request. */
public record ResultadoLoteLiberacion(int total, int exitosas, int rechazadas,
        List<ResultadoLiberacionOperacion> resultados) {

    public static ResultadoLoteLiberacion de(List<ResultadoLiberacionOperacion> resultados) {
        int exitosas = (int) resultados.stream().filter(ResultadoLiberacionOperacion::exitosa).count();
        return new ResultadoLoteLiberacion(resultados.size(), exitosas, resultados.size() - exitosas,
                List.copyOf(resultados));
    }
}
