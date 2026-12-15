package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.CodigoRechazoLiberacion;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoCargo;
import cl.bancoaustral.tav.msoperaciones.domain.EstadoOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.RechazoLiberacion;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Resultado de una operación del lote (spec HU-05, LoteLiberacionResponse). Número, estado, estado de cargo y fecha
 * son los de la operación tras procesarla; nulos si no se encontró o no se pudo leer.
 */
public record ResultadoLiberacionOperacion(UUID operacionId, Long numero, Resultado resultado, EstadoOperacion estado,
        EstadoCargo estadoCargo, LocalDate fechaCurse, CodigoRechazoLiberacion codigoError, String mensaje) {

    public enum Resultado { LIBERADA, RECHAZADA }

    public boolean exitosa() {
        return resultado == Resultado.LIBERADA;
    }

    static ResultadoLiberacionOperacion liberada(Operacion operacion) {
        return new ResultadoLiberacionOperacion(operacion.id(), operacion.numero(), Resultado.LIBERADA,
                operacion.estado(), operacion.estadoCargo(), operacion.datos().fechaCurse().valor(), null, null);
    }

    static ResultadoLiberacionOperacion rechazada(Operacion operacion, RechazoLiberacion rechazo) {
        return new ResultadoLiberacionOperacion(operacion.id(), operacion.numero(), Resultado.RECHAZADA,
                operacion.estado(), operacion.estadoCargo(), operacion.datos().fechaCurse().valor(), rechazo.codigo(),
                rechazo.mensaje());
    }

    static ResultadoLiberacionOperacion sinOperacion(UUID id, CodigoRechazoLiberacion codigo) {
        return new ResultadoLiberacionOperacion(id, null, Resultado.RECHAZADA, null, null, null, codigo,
                codigo.mensaje());
    }
}
