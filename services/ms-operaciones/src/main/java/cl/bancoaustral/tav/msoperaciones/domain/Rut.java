package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * RUT chileno validado con módulo 11 (RN-01). Formato del sistema: sin puntos y con guion; el DV {@code k} se
 * acepta y se guarda como {@code K}. Los puntos los quita el BFF antes de llegar aquí.
 */
public record Rut(String valor) {

    private static final Pattern FORMATO = Pattern.compile("^([1-9][0-9]{0,7})-([0-9K])$");

    public Rut {
        if (valor == null) {
            throw new IllegalArgumentException("RUT inválido");
        }
        valor = valor.toUpperCase(Locale.ROOT);
        var m = FORMATO.matcher(valor);
        if (!m.matches() || m.group(2).charAt(0) != digitoVerificador(Integer.parseInt(m.group(1)))) {
            throw new IllegalArgumentException("RUT inválido");
        }
    }

    /** true si el texto es un RUT válido en el formato del sistema. */
    public static boolean esValido(String texto) {
        try {
            new Rut(texto);
            return true;
        } catch (IllegalArgumentException e) {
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

    @Override
    public String toString() {
        return valor;
    }
}
