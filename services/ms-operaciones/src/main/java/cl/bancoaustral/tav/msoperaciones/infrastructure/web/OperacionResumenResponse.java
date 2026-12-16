package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.LocalDate;
import java.util.UUID;

/** Fila del listado de la consulta (HU-06). La cuenta va completa: la consulta no la enmascara (decisión D4). */
public record OperacionResumenResponse(UUID id, long numero, String cuentaCargo, String nombreBeneficiario,
        String bancoAbonoNombre, long monto, LocalDate fechaCurse, String estado, String estadoCargo) {

    static OperacionResumenResponse de(Operacion o) {
        var d = o.datos();
        return new OperacionResumenResponse(o.id(), o.numero(), d.cuentaCargo(), d.nombreBeneficiario(),
                d.bancoAbonoNombre(), d.monto().valor(), d.fechaCurse().valor(), o.estado().name(),
                o.estadoCargo().name());
    }
}
