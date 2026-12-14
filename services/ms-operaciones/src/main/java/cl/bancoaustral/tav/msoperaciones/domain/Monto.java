package cl.bancoaustral.tav.msoperaciones.domain;

/**
 * Monto en pesos enteros (RN-03): mínimo 1. No hay máximo de negocio; el máximo técnico es lo que cabe en
 * {@code numeric(15,0)} (readme §3).
 */
public record Monto(long valor) {

    public static final long MINIMO = 1;
    public static final long MAXIMO = 999_999_999_999_999L;

    public Monto {
        if (valor < MINIMO || valor > MAXIMO) {
            throw new IllegalArgumentException("Monto fuera de rango");
        }
    }

    public static boolean esValido(long valor) {
        return valor >= MINIMO && valor <= MAXIMO;
    }
}
