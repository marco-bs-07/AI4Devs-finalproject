package cl.bancoaustral.tav.simcorecuentas.domain;

import java.util.Objects;

/**
 * Cuenta corriente del core. Inmutable: cargar y abonar devuelven una cuenta nueva con el saldo actualizado.
 * El saldo nunca queda negativo.
 */
public record Cuenta(String numero, Rut rutTitular, String moneda, long saldo, EstadoCuenta estado,
        boolean simularTimeout) {

    public Cuenta {
        Objects.requireNonNull(numero, "numero");
        Objects.requireNonNull(rutTitular, "rutTitular");
        Objects.requireNonNull(moneda, "moneda");
        Objects.requireNonNull(estado, "estado");
        if (saldo < 0) {
            throw new IllegalArgumentException("El saldo no puede ser negativo");
        }
    }

    /** RN-18: el bloqueo se evalúa antes que el saldo. */
    public ResultadoCargo evaluarCargo(long monto) {
        exigirPositivo(monto);
        if (estado == EstadoCuenta.BLOQUEADA) {
            return ResultadoCargo.CUENTA_BLOQUEADA;
        }
        return monto > saldo ? ResultadoCargo.SALDO_INSUFICIENTE : ResultadoCargo.OK;
    }

    public Cuenta cargar(long monto) {
        if (evaluarCargo(monto) != ResultadoCargo.OK) {
            throw new IllegalStateException("Cargo no permitido sobre la cuenta " + enmascarar(numero));
        }
        return conSaldo(saldo - monto);
    }

    /** Abono de una reversa: se permite en cualquier estado (decisión 4 de la spec HU-12a). */
    public Cuenta abonar(long monto) {
        exigirPositivo(monto);
        return conSaldo(Math.addExact(saldo, monto));
    }

    private Cuenta conSaldo(long nuevoSaldo) {
        return new Cuenta(numero, rutTitular, moneda, nuevoSaldo, estado, simularTimeout);
    }

    private static void exigirPositivo(long monto) {
        if (monto < 1) {
            throw new IllegalArgumentException("El monto debe ser mayor que cero");
        }
    }

    /** Para logs: nunca se registra el número completo (CLAUDE.md raíz). */
    public static String enmascarar(String numero) {
        if (numero == null) {
            return "****";
        }
        return "****" + numero.substring(Math.max(0, numero.length() - 4));
    }
}
