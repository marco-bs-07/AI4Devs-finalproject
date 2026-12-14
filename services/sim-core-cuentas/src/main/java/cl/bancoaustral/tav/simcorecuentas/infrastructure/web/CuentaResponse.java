package cl.bancoaustral.tav.simcorecuentas.infrastructure.web;

import cl.bancoaustral.tav.simcorecuentas.domain.Cuenta;

public record CuentaResponse(String numero, String moneda, long saldo, String estado) {

    static CuentaResponse de(Cuenta c) {
        return new CuentaResponse(c.numero(), c.moneda(), c.saldo(), c.estado().name());
    }
}
