package cl.bancoaustral.tav.msoperaciones.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Transferencia de alto valor (agregado raíz). En HU-03 solo se registra: no hay métodos de edición (RN-22). El
 * número lo asigna la base de datos al guardar (desde 1000).
 */
public final class Operacion {

    /** Corte horario de Chile (RN-05): desde las 16:00:00 la fecha de curse no puede ser hoy. */
    public static final LocalTime CORTE = LocalTime.of(16, 0);
    /** Código de Banco Austral: con él, la cuenta abono no puede ser la misma cuenta cargo. */
    public static final String BANCO_PROPIO = "101";
    public static final String MONEDA = "CLP";

    private final UUID id;
    private final Long numero;
    private final DatosRegistro datos;
    private final EstadoOperacion estado;
    private final EstadoCargo estadoCargo;
    private final Instant creadoEn;
    private final Instant actualizadoEn;

    public Operacion(UUID id, Long numero, DatosRegistro datos, EstadoOperacion estado, EstadoCargo estadoCargo,
            Instant creadoEn, Instant actualizadoEn) {
        this.id = Objects.requireNonNull(id, "id");
        this.numero = numero;
        this.datos = Objects.requireNonNull(datos, "datos");
        this.estado = Objects.requireNonNull(estado, "estado");
        this.estadoCargo = Objects.requireNonNull(estadoCargo, "estadoCargo");
        this.creadoEn = Objects.requireNonNull(creadoEn, "creadoEn");
        this.actualizadoEn = Objects.requireNonNull(actualizadoEn, "actualizadoEn");
    }

    /** Registra una operación nueva: REGISTRADA y SIN_CARGO, tras validar las reglas locales de negocio. */
    public static Operacion registrar(DatosRegistro datos, Clock reloj) {
        validarCorteHorario(datos.fechaCurse(), ZonedDateTime.now(reloj));
        validarCuentaAbono(datos.cuentaCargo(), datos.bancoAbonoCodigo(), datos.cuentaAbono());
        // Microsegundos: la precisión de timestamptz, para que la respuesta coincida con lo guardado
        Instant ahora = reloj.instant().truncatedTo(ChronoUnit.MICROS);
        return new Operacion(UUID.randomUUID(), null, datos, EstadoOperacion.REGISTRADA, EstadoCargo.SIN_CARGO, ahora,
                ahora);
    }

    /** RN-05 en el registro (decisión 1 de HU-03): desde las 16:00 de Chile, una fecha igual a hoy es un error. */
    public static void validarCorteHorario(FechaCurse fecha, ZonedDateTime ahoraEnChile) {
        if (fecha.esHoy(ahoraEnChile.toLocalDate()) && !ahoraEnChile.toLocalTime().isBefore(CORTE)) {
            throw new CorteHorarioException();
        }
    }

    /** Decisión 2 de HU-03: en Banco Austral la cuenta abono no puede ser la cuenta cargo; otra cuenta sí. */
    public static void validarCuentaAbono(String cuentaCargo, String bancoAbonoCodigo, String cuentaAbono) {
        if (BANCO_PROPIO.equals(bancoAbonoCodigo) && cuentaCargo.equals(cuentaAbono)) {
            throw new CuentaAbonoIgualCargoException();
        }
    }

    /** Evento REGISTRO del historial (null → REGISTRADA), con el usuario que registró. */
    public EventoHistorial eventoRegistro() {
        return new EventoHistorial(UUID.randomUUID(), id, null, EstadoOperacion.REGISTRADA, TipoEvento.REGISTRO,
                datos.usuarioId(), null, creadoEn);
    }

    public UUID id() { return id; }
    public Long numero() { return numero; }
    public DatosRegistro datos() { return datos; }
    public EstadoOperacion estado() { return estado; }
    public EstadoCargo estadoCargo() { return estadoCargo; }
    public Instant creadoEn() { return creadoEn; }
    public Instant actualizadoEn() { return actualizadoEn; }
}
