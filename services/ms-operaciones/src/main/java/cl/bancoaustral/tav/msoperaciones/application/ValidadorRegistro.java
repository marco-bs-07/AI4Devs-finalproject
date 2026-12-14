package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.ErrorDeCampo;
import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.FechaFueraDeRangoException;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;
import cl.bancoaustral.tav.msoperaciones.domain.SolicitudInvalidaException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reglas de formato y rango de la solicitud (spec HU-03, "Reglas de los campos"). Reúne todos los errores y los
 * informa juntos. No llama a otros servicios: una fecha fuera de rango se rechaza aquí, sin consultar el calendario.
 */
public final class ValidadorRegistro {

    public static final String OBLIGATORIO = "OBLIGATORIO";
    public static final String VALOR_INVALIDO = "VALOR_INVALIDO";
    public static final String LONGITUD_INVALIDA = "LONGITUD_INVALIDA";
    public static final String RUT_INVALIDO = "RUT_INVALIDO";
    public static final String MONTO_INVALIDO = "MONTO_INVALIDO";

    static final int NOMBRE_MIN = 2;
    static final int NOMBRE_MAX = 120;
    static final int GLOSA_MAX = 100;
    private static final Pattern CUENTA = Pattern.compile("^[0-9]{1,20}$");
    private static final Pattern BANCO = Pattern.compile("^[0-9]{3}$");
    /** Caracteres de control (NUL, saltos de línea, tabuladores…): PostgreSQL rechaza el NUL y no tienen uso aquí. */
    private static final Pattern CONTROL = Pattern.compile("\\p{Cc}");
    private static final Pattern FECHA = Pattern.compile("^[0-9]{4}-[0-9]{2}-[0-9]{2}$");

    private ValidadorRegistro() {}

    public static CamposRegistro validar(SolicitudRegistro s, LocalDate hoy) {
        List<ErrorDeCampo> errores = new ArrayList<>(s.erroresDeTipo());
        Set<String> conErrorDeTipo = new HashSet<>();
        s.erroresDeTipo().forEach(e -> conErrorDeTipo.add(e.campo()));
        var v = new Acumulador(errores, conErrorDeTipo);

        String cuentaCargo = v.patron("cuentaCargo", s.cuentaCargo(), CUENTA);
        Rut rut = v.rut("rutBeneficiario", s.rutBeneficiario());
        String nombre = v.nombre("nombreBeneficiario", s.nombreBeneficiario());
        String banco = v.patron("bancoAbonoCodigo", s.bancoAbonoCodigo(), BANCO);
        String cuentaAbono = v.patron("cuentaAbono", s.cuentaAbono(), CUENTA);
        Monto monto = v.monto("monto", s.monto());
        FechaCurse fecha = v.fecha("fechaCurse", s.fechaCurse(), hoy);
        String glosa = v.glosa("glosa", s.glosa());

        if (!errores.isEmpty()) {
            throw new SolicitudInvalidaException(errores);
        }
        return new CamposRegistro(cuentaCargo, rut, nombre, banco, cuentaAbono, monto, fecha, glosa);
    }

    private record Acumulador(List<ErrorDeCampo> errores, Set<String> omitidos) {

        boolean omitir(String campo) {
            return omitidos.contains(campo);
        }

        void error(String campo, String codigo) {
            errores.add(new ErrorDeCampo(campo, codigo));
        }

        boolean faltante(String campo, String valor) {
            if (valor == null || valor.isBlank()) {
                error(campo, OBLIGATORIO);
                return true;
            }
            return false;
        }

        String patron(String campo, String valor, Pattern patron) {
            if (omitir(campo) || faltante(campo, valor)) {
                return null;
            }
            if (!patron.matcher(valor).matches()) {
                error(campo, VALOR_INVALIDO);
                return null;
            }
            return valor;
        }

        Rut rut(String campo, String valor) {
            if (omitir(campo) || faltante(campo, valor)) {
                return null;
            }
            if (!Rut.esValido(valor)) {
                error(campo, RUT_INVALIDO);
                return null;
            }
            return new Rut(valor);
        }

        String nombre(String campo, String valor) {
            if (omitir(campo) || faltante(campo, valor)) {
                return null;
            }
            String limpio = valor.strip();
            if (CONTROL.matcher(limpio).find()) {
                error(campo, VALOR_INVALIDO);
                return null;
            }
            int largo = limpio.codePointCount(0, limpio.length());
            if (largo < NOMBRE_MIN || largo > NOMBRE_MAX) {
                error(campo, LONGITUD_INVALIDA);
                return null;
            }
            return limpio;
        }

        Monto monto(String campo, Long valor) {
            if (omitir(campo)) {
                return null;
            }
            if (valor == null) {
                error(campo, OBLIGATORIO);
                return null;
            }
            if (!Monto.esValido(valor)) {
                error(campo, MONTO_INVALIDO);
                return null;
            }
            return new Monto(valor);
        }

        FechaCurse fecha(String campo, String valor, LocalDate hoy) {
            if (omitir(campo) || faltante(campo, valor)) {
                return null;
            }
            LocalDate fecha;
            try {
                // ISO_LOCAL_DATE es estricto: 2026-02-30 no se ajusta al 28
                fecha = FECHA.matcher(valor).matches() ? LocalDate.parse(valor) : null;
            } catch (DateTimeParseException e) {
                fecha = null;
            }
            if (fecha == null) {
                error(campo, VALOR_INVALIDO);
                return null;
            }
            try {
                return FechaCurse.de(fecha, hoy);
            } catch (FechaFueraDeRangoException e) {
                error(campo, e.codigo());
                return null;
            }
        }

        String glosa(String campo, String valor) {
            if (omitir(campo) || valor == null || valor.isBlank()) {
                return null;
            }
            String limpia = valor.strip();
            if (CONTROL.matcher(limpia).find()) {
                error(campo, VALOR_INVALIDO);
                return null;
            }
            if (limpia.codePointCount(0, limpia.length()) > GLOSA_MAX) {
                error(campo, LONGITUD_INVALIDA);
                return null;
            }
            return limpia;
        }
    }
}
