package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

/** Operación registrada (readme §4, Operacion), más el nombre del banco abono. creadoEn va con el offset de Chile. */
public record OperacionResponse(UUID id, long numero, String cuentaCargo, String rutBeneficiario,
        String nombreBeneficiario, String bancoAbonoCodigo, String bancoAbonoNombre, String cuentaAbono, long monto,
        LocalDate fechaCurse, String glosa, String estado, String estadoCargo, OffsetDateTime creadoEn) {

    static OperacionResponse de(Operacion o, ZoneId zona) {
        DatosRegistro d = o.datos();
        return new OperacionResponse(o.id(), o.numero(), d.cuentaCargo(), d.rutBeneficiario().valor(),
                d.nombreBeneficiario(), d.bancoAbonoCodigo(), d.bancoAbonoNombre(), d.cuentaAbono(), d.monto().valor(),
                d.fechaCurse().valor(), d.glosa(), o.estado().name(), o.estadoCargo().name(),
                o.creadoEn().atZone(zona).toOffsetDateTime());
    }
}
