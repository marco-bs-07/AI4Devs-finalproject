package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.application.DetalleOperacion;
import cl.bancoaustral.tav.msoperaciones.domain.EventoHistorial;
import cl.bancoaustral.tav.msoperaciones.domain.Firma;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Detalle de una operación (HU-06): los datos, las firmas aceptadas y el historial completo en orden cronológico.
 * Los usuarios van como id; el BFF agrega el nombre y el RUT (decisión D2). Fechas con el offset de Chile.
 */
public record OperacionDetalleResponse(UUID id, long numero, String cuentaCargo, String rutBeneficiario,
        String nombreBeneficiario, String bancoAbonoCodigo, String bancoAbonoNombre, String cuentaAbono, long monto,
        LocalDate fechaCurse, String glosa, String estado, String estadoCargo, OffsetDateTime creadoEn,
        String grupoFirmaCompleta, String motivoRechazo, UUID usuarioRegistroId, UUID usuarioLiberacionId,
        OffsetDateTime liberadaEn, List<FirmaResponse> firmas, List<EventoResponse> historial) {

    public record FirmaResponse(UUID usuarioId, String rutFirmante, String resultado, String grupoCompletado,
            OffsetDateTime firmadoEn) {}

    public record EventoResponse(String estadoAnterior, String estadoNuevo, String evento, UUID usuarioId,
            String detalle, OffsetDateTime ocurridoEn) {}

    static OperacionDetalleResponse de(DetalleOperacion detalle, ZoneId zona) {
        var o = detalle.operacion();
        var d = o.datos();
        return new OperacionDetalleResponse(o.id(), o.numero(), d.cuentaCargo(), d.rutBeneficiario().valor(),
                d.nombreBeneficiario(), d.bancoAbonoCodigo(), d.bancoAbonoNombre(), d.cuentaAbono(), d.monto().valor(),
                d.fechaCurse().valor(), d.glosa(), o.estado().name(), o.estadoCargo().name(),
                hora(o.creadoEn(), zona), o.grupoFirmaCompleta(),
                o.motivoRechazo() == null ? null : o.motivoRechazo().name(), d.usuarioId(), o.usuarioLiberacionId(),
                hora(o.liberadaEn(), zona), detalle.firmas().stream().map(f -> firma(f, zona)).toList(),
                detalle.historial().stream().map(e -> evento(e, zona)).toList());
    }

    private static FirmaResponse firma(Firma f, ZoneId zona) {
        return new FirmaResponse(f.usuarioId(), f.rutFirmante().valor(), f.resultado().name(), f.grupoCompletado(),
                hora(f.firmadoEn(), zona));
    }

    private static EventoResponse evento(EventoHistorial e, ZoneId zona) {
        return new EventoResponse(e.estadoAnterior() == null ? null : e.estadoAnterior().name(),
                e.estadoNuevo().name(), e.evento().name(), e.usuarioId(), e.detalle(), hora(e.ocurridoEn(), zona));
    }

    private static OffsetDateTime hora(Instant instante, ZoneId zona) {
        return instante == null ? null : instante.atZone(zona).toOffsetDateTime();
    }
}
