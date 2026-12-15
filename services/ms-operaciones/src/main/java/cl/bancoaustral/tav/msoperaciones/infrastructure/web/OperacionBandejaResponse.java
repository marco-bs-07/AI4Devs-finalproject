package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.LocalDate;
import java.util.UUID;

/** Fila de la bandeja de firma (spec HU-04). La cuenta cargo va completa: la enmascara el frontend al mostrarla. */
public record OperacionBandejaResponse(UUID id, long numero, String cuentaCargo, String nombreBeneficiario,
        String bancoAbonoNombre, long monto, LocalDate fechaCurse, String estado) {

    static OperacionBandejaResponse de(Operacion o) {
        var d = o.datos();
        return new OperacionBandejaResponse(o.id(), o.numero(), d.cuentaCargo(), d.nombreBeneficiario(),
                d.bancoAbonoNombre(), d.monto().valor(), d.fechaCurse().valor(), o.estado().name());
    }
}
