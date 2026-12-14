package cl.bancoaustral.tav.simcorecuentas.application.port.out;

import java.util.function.Supplier;

/** Ejecuta un bloque en una transacción nueva. Si el bloque lanza, se hace rollback y la excepción se propaga. */
public interface TransaccionPort {
    <T> T ejecutar(Supplier<T> bloque);
}
