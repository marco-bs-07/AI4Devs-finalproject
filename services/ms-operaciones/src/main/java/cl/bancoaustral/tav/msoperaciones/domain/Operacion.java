package cl.bancoaustral.tav.msoperaciones.domain;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Transferencia de alto valor (agregado raíz). Inmutable: cada transición devuelve una operación nueva. No hay
 * métodos de edición de los datos (RN-22). El número lo asigna la base de datos al guardar (desde 1000); la
 * versión es la del bloqueo optimista.
 */
public final class Operacion {

    /** Corte horario de Chile (RN-05): desde las 16:00:00 la fecha de curse no puede ser hoy. */
    public static final LocalTime CORTE = LocalTime.of(16, 0);
    /** Código de Banco Austral: con él, la cuenta abono no puede ser la misma cuenta cargo. */
    public static final String BANCO_PROPIO = "101";
    public static final String MONEDA = "CLP";
    /** Hora de negocio (CLAUDE.md): las fechas y el corte se evalúan siempre en Chile. */
    public static final ZoneId ZONA_CHILE = ZoneId.of("America/Santiago");

    private final UUID id;
    private final Long numero;
    private final DatosRegistro datos;
    private final EstadoOperacion estado;
    private final EstadoCargo estadoCargo;
    private final Instant creadoEn;
    private final Instant actualizadoEn;
    private final String grupoFirmaCompleta;
    private final int version;

    public Operacion(UUID id, Long numero, DatosRegistro datos, EstadoOperacion estado, EstadoCargo estadoCargo,
            Instant creadoEn, Instant actualizadoEn) {
        this(id, numero, datos, estado, estadoCargo, creadoEn, actualizadoEn, null, 0);
    }

    public Operacion(UUID id, Long numero, DatosRegistro datos, EstadoOperacion estado, EstadoCargo estadoCargo,
            Instant creadoEn, Instant actualizadoEn, String grupoFirmaCompleta, int version) {
        this.id = Objects.requireNonNull(id, "id");
        this.numero = numero;
        this.datos = Objects.requireNonNull(datos, "datos");
        this.estado = Objects.requireNonNull(estado, "estado");
        this.estadoCargo = Objects.requireNonNull(estadoCargo, "estadoCargo");
        this.creadoEn = Objects.requireNonNull(creadoEn, "creadoEn");
        this.actualizadoEn = Objects.requireNonNull(actualizadoEn, "actualizadoEn");
        this.grupoFirmaCompleta = grupoFirmaCompleta;
        this.version = version;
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

    /**
     * Primera fecha de curse que todavía se puede firmar (spec HU-04, decisiones 1 y 5): hoy antes de las 16:00 de
     * Chile, mañana desde las 16:00. La usa también la bandeja.
     */
    public static LocalDate primeraFechaFirmable(Instant ahora) {
        ZonedDateTime enChile = ahora.atZone(ZONA_CHILE);
        LocalDate hoy = enChile.toLocalDate();
        return enChile.toLocalTime().isBefore(CORTE) ? hoy : hoy.plusDays(1);
    }

    /**
     * Validaciones locales de la firma, sin consultar poderes, en el orden de la spec: estado → firma duplicada →
     * fecha vencida → corte de las 16:00 de hoy.
     */
    public Optional<RechazoFirma> rechazoDeFirma(UUID usuarioId, Collection<Firma> firmas, Instant ahora) {
        if (estado != EstadoOperacion.REGISTRADA && estado != EstadoOperacion.FIRMA_PARCIAL) {
            return Optional.of(RechazoFirma.de(CodigoRechazoFirma.ESTADO_INVALIDO));
        }
        if (firmas.stream().anyMatch(f -> f.usuarioId().equals(usuarioId))) {
            return Optional.of(RechazoFirma.de(CodigoRechazoFirma.FIRMA_DUPLICADA));
        }
        LocalDate hoy = ahora.atZone(ZONA_CHILE).toLocalDate();
        LocalDate fecha = datos.fechaCurse().valor();
        if (fecha.isBefore(hoy)) {
            return Optional.of(new RechazoFirma(CodigoRechazoFirma.ESTADO_INVALIDO, RechazoFirma.FECHA_VENCIDA));
        }
        if (fecha.isBefore(primeraFechaFirmable(ahora))) {
            return Optional.of(RechazoFirma.de(CodigoRechazoFirma.CORTE_HORARIO));
        }
        return Optional.empty();
    }

    /**
     * Aplica una firma aceptada por sim-firmas-poderes (RN-12): FIRMA_PARCIAL, o FIRMADA con el grupo que la
     * completó. La versión sube en uno (la persistencia la compara con la leída).
     */
    public FirmaAceptada firmar(Firmante firmante, EvaluacionPoderes evaluacion, Instant ahora) {
        if (!evaluacion.resultado().aceptada()) {
            throw new IllegalArgumentException("Solo se aplica una firma aceptada");
        }
        if (estado != EstadoOperacion.REGISTRADA && estado != EstadoOperacion.FIRMA_PARCIAL) {
            throw new IllegalStateException("La operación " + id + " no admite firmas");
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.MICROS);
        boolean completa = evaluacion.resultado() == ResultadoEvaluacion.FIRMA_COMPLETA;
        EstadoOperacion nuevo = completa ? EstadoOperacion.FIRMADA : EstadoOperacion.FIRMA_PARCIAL;
        var firmada = new Operacion(id, numero, datos, nuevo, estadoCargo, creadoEn, momento,
                completa ? evaluacion.grupo() : grupoFirmaCompleta, version + 1);
        var firma = new Firma(UUID.randomUUID(), id, firmante.usuarioId(), firmante.rut(),
                completa ? TipoFirma.COMPLETA : TipoFirma.PARCIAL, completa ? evaluacion.grupo() : null, momento);
        var evento = new EventoHistorial(UUID.randomUUID(), id, estado, nuevo, TipoEvento.FIRMA,
                firmante.usuarioId(), completa ? "Grupo " + evaluacion.grupo() : null, momento);
        return new FirmaAceptada(firmada, firma, evento);
    }

    /** Evento FIRMA_RECHAZADA (decisión 4 de HU-04): el estado no cambia y el detalle es el código. */
    public EventoHistorial eventoFirmaRechazada(UUID usuarioId, CodigoRechazoFirma codigo, Instant ahora) {
        return new EventoHistorial(UUID.randomUUID(), id, estado, estado, TipoEvento.FIRMA_RECHAZADA, usuarioId,
                codigo.name(), ahora.truncatedTo(ChronoUnit.MICROS));
    }

    public UUID id() { return id; }
    public Long numero() { return numero; }
    public DatosRegistro datos() { return datos; }
    public EstadoOperacion estado() { return estado; }
    public EstadoCargo estadoCargo() { return estadoCargo; }
    public Instant creadoEn() { return creadoEn; }
    public Instant actualizadoEn() { return actualizadoEn; }
    public String grupoFirmaCompleta() { return grupoFirmaCompleta; }
    public int version() { return version; }
}
