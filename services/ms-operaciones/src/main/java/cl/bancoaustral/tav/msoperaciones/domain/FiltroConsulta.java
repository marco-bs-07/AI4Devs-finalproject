package cl.bancoaustral.tav.msoperaciones.domain;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Filtro del listado de operaciones (HU-06): estado, rango de fecha de curse (D1, ambos extremos incluidos y
 * opcionales), página (desde 0) y tamaño de página. Todos los errores se informan juntos (400, errores[]).
 */
public record FiltroConsulta(EstadoOperacion estado, LocalDate desde, LocalDate hasta, int pagina, int tamano) {

    public static final int TAMANO_POR_DEFECTO = 20;
    public static final int TAMANO_MAXIMO = 50;
    public static final long RANGO_MAXIMO_DIAS = 366;

    public FiltroConsulta {
        List<ErrorDeCampo> errores = new ArrayList<>();
        validarResto(desde, hasta, pagina, tamano, errores);
        if (!errores.isEmpty()) {
            throw new SolicitudInvalidaException(errores);
        }
    }

    /** Sin filtros: todas las operaciones, primera página de 20. */
    public static FiltroConsulta sinFiltros() {
        return new FiltroConsulta(null, null, null, 0, TAMANO_POR_DEFECTO);
    }

    /** Interpreta los parámetros tal como llegan en la query (null o vacío = no informado). */
    public static FiltroConsulta leer(String estado, String desde, String hasta, String pagina, String tamano) {
        List<ErrorDeCampo> errores = new ArrayList<>();
        EstadoOperacion e = vacio(estado) ? null : estado(estado.trim(), errores);
        LocalDate d = vacio(desde) ? null : fecha("desde", desde.trim(), errores);
        LocalDate h = vacio(hasta) ? null : fecha("hasta", hasta.trim(), errores);
        Integer p = vacio(pagina) ? Integer.valueOf(0) : entero("pagina", pagina.trim(), errores);
        Integer t = vacio(tamano) ? Integer.valueOf(TAMANO_POR_DEFECTO) : entero("tamano", tamano.trim(), errores);
        validarResto(d, h, p == null ? 0 : p, t == null ? TAMANO_POR_DEFECTO : t, errores);
        if (!errores.isEmpty()) {
            throw new SolicitudInvalidaException(errores);
        }
        return new FiltroConsulta(e, d, h, p, t);
    }

    public long desplazamiento() {
        return (long) pagina * tamano;
    }

    private static void validarResto(LocalDate desde, LocalDate hasta, int pagina, int tamano,
            List<ErrorDeCampo> errores) {
        if (desde != null && hasta != null) {
            if (desde.isAfter(hasta) || ChronoUnit.DAYS.between(desde, hasta) + 1 > RANGO_MAXIMO_DIAS) {
                errores.add(new ErrorDeCampo("hasta", "RANGO_INVALIDO"));
            }
        }
        if (pagina < 0) {
            agregar(errores, "pagina");
        }
        if (tamano < 1 || tamano > TAMANO_MAXIMO) {
            agregar(errores, "tamano");
        }
    }

    private static void agregar(List<ErrorDeCampo> errores, String campo) {
        var error = new ErrorDeCampo(campo, "VALOR_INVALIDO");
        if (!errores.contains(error)) {
            errores.add(error);
        }
    }

    private static EstadoOperacion estado(String texto, List<ErrorDeCampo> errores) {
        for (EstadoOperacion e : EstadoOperacion.values()) {
            if (e.name().equals(texto)) {
                return e;
            }
        }
        errores.add(new ErrorDeCampo("estado", "VALOR_INVALIDO"));
        return null;
    }

    private static LocalDate fecha(String campo, String texto, List<ErrorDeCampo> errores) {
        try {
            if (texto.matches("\\d{4}-\\d{2}-\\d{2}")) {
                return LocalDate.parse(texto);
            }
        } catch (DateTimeParseException e) {
            // cae al error de abajo (por ejemplo, 2026-02-30)
        }
        errores.add(new ErrorDeCampo(campo, "VALOR_INVALIDO"));
        return null;
    }

    private static Integer entero(String campo, String texto, List<ErrorDeCampo> errores) {
        if (texto.matches("-?\\d{1,9}")) {
            return Integer.valueOf(texto);
        }
        errores.add(new ErrorDeCampo(campo, "VALOR_INVALIDO"));
        return null;
    }

    private static boolean vacio(String texto) {
        return texto == null || texto.isBlank();
    }
}
