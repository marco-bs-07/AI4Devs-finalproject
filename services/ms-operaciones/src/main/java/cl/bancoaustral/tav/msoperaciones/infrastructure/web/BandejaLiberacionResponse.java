package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.application.BandejaLiberacion;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Bandeja de liberación (spec HU-05): aviso de corte, saldos de las cuentas de la empresa (null si el core no
 * respondió) y las FIRMADAS con su marca de liberable ahora. Las cuentas van completas: el frontend las enmascara.
 */
public record BandejaLiberacionResponse(boolean corteHorario, List<Saldo> saldos, List<Fila> operaciones) {

    public record Saldo(String cuenta, long saldo, boolean bloqueada) {}

    public record Fila(UUID id, long numero, String cuentaCargo, String nombreBeneficiario, String bancoAbonoNombre,
            long monto, LocalDate fechaCurse, boolean liberableAhora) {}

    static BandejaLiberacionResponse de(BandejaLiberacion b) {
        List<Saldo> saldos = b.saldos() == null ? null
                : b.saldos().stream().map(s -> new Saldo(s.cuenta(), s.saldo(), s.bloqueada())).toList();
        List<Fila> filas = b.operaciones().stream().map(l -> {
            var o = l.operacion();
            var d = o.datos();
            return new Fila(o.id(), o.numero(), d.cuentaCargo(), d.nombreBeneficiario(), d.bancoAbonoNombre(),
                    d.monto().valor(), d.fechaCurse().valor(), l.liberableAhora());
        }).toList();
        return new BandejaLiberacionResponse(b.corteHorario(), saldos, filas);
    }
}
