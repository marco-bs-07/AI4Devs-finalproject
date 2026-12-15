package cl.bancoaustral.tav.simfirmaspoderes.domain;

import java.util.regex.Pattern;

/**
 * RUT chileno en el formato del sistema: sin puntos, con guion y DV en mayúscula ({@code 76123456-0}).
 * Validado con módulo 11. No se normaliza nada: otro formato es inválido (mismo criterio que sim-core-cuentas, spec HU-12a decisión 5).
 */
public record Rut(String valor) {

    private static final Pattern FORMATO = Pattern.compile("^([1-9][0-9]{0,7})-([0-9K])$");

    public Rut {
        if (valor == null) {
            throw new RutInvalidoException();
        }
        var m = FORMATO.matcher(valor);
        if (!m.matches() || m.group(2).charAt(0) != digitoVerificador(Integer.parseInt(m.group(1)))) {
            throw new RutInvalidoException();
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
