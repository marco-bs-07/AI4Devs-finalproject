package cl.bancoaustral.tav.simcorecuentas.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Movimiento del core. {@code (idOperacion, tipo)} es único: es la clave de idempotencia. */
public record Movimiento(UUID id, String cuentaNumero, UUID idOperacion, TipoMovimiento tipo, long monto,
        long saldoResultante, Instant creadoEn) {

    public Movimiento {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(cuentaNumero, "cuentaNumero");
        Objects.requireNonNull(idOperacion, "idOperacion");
        Objects.requireNonNull(tipo, "tipo");
        Objects.requireNonNull(creadoEn, "creadoEn");
    }
}
