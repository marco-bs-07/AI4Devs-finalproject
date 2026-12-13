package cl.bancoaustral.tav.msusuarios.domain;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * RUT chileno validado con módulo 11 (RN-01). Acepta puntos, ceros a la izquierda, espacios al inicio y
 * al final, y DV en minúscula. El guion es obligatorio. Forma normalizada: {@code 12345678-5}, con K mayúscula.
 */
public final class Rut {

    private static final Pattern FORMATO = Pattern.compile("^0*([1-9][0-9]{0,7})-([0-9K])$");

    private final int numero;
    private final char dv;

    private Rut(int numero, char dv) {
        this.numero = numero;
        this.dv = dv;
    }

    public static Rut de(String texto) {
        if (texto == null) {
            throw new RutInvalidoException();
        }
        var limpio = texto.strip().replace(".", "").toUpperCase();
        var m = FORMATO.matcher(limpio);
        if (!m.matches()) {
            throw new RutInvalidoException();
        }
        int numero = Integer.parseInt(m.group(1));
        char dv = m.group(2).charAt(0);
        if (dv != digitoVerificador(numero)) {
            throw new RutInvalidoException();
        }
        return new Rut(numero, dv);
    }

    public static boolean esValido(String texto) {
        try {
            de(texto);
            return true;
        } catch (RutInvalidoException e) {
            return false;
        }
    }

    static char digitoVerificador(int numero) {
        int suma = 0;
        int multiplicador = 2;
        for (int n = numero; n > 0; n /= 10) {
            suma += (n % 10) * multiplicador;
            multiplicador = multiplicador == 7 ? 2 : multiplicador + 1;
        }
        int resto = 11 - (suma % 11);
        return resto == 11 ? '0' : resto == 10 ? 'K' : (char) ('0' + resto);
    }

    public String normalizado() {
        return numero + "-" + dv;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Rut otro && otro.numero == numero && otro.dv == dv;
    }

    @Override
    public int hashCode() {
        return Objects.hash(numero, dv);
    }

    @Override
    public String toString() {
        return normalizado();
    }
}
