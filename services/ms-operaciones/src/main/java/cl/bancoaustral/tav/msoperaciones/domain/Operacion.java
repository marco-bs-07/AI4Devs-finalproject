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
    private final MotivoRechazoCore motivoRechazo;
    private final UUID usuarioLiberacionId;
    private final Instant liberadaEn;

    public Operacion(UUID id, Long numero, DatosRegistro datos, EstadoOperacion estado, EstadoCargo estadoCargo,
            Instant creadoEn, Instant actualizadoEn) {
        this(id, numero, datos, estado, estadoCargo, creadoEn, actualizadoEn, null, 0);
    }

    public Operacion(UUID id, Long numero, DatosRegistro datos, EstadoOperacion estado, EstadoCargo estadoCargo,
            Instant creadoEn, Instant actualizadoEn, String grupoFirmaCompleta, int version) {
        this(id, numero, datos, estado, estadoCargo, creadoEn, actualizadoEn, grupoFirmaCompleta, version, null, null,
                null);
    }

    /** Con los datos de la liberación (HU-05): motivo del rechazo del core, quién liberó y cuándo. */
    public Operacion(UUID id, Long numero, DatosRegistro datos, EstadoOperacion estado, EstadoCargo estadoCargo,
            Instant creadoEn, Instant actualizadoEn, String grupoFirmaCompleta, int version,
            MotivoRechazoCore motivoRechazo, UUID usuarioLiberacionId, Instant liberadaEn) {
        this.id = Objects.requireNonNull(id, "id");
        this.numero = numero;
        this.datos = Objects.requireNonNull(datos, "datos");
        this.estado = Objects.requireNonNull(estado, "estado");
        this.estadoCargo = Objects.requireNonNull(estadoCargo, "estadoCargo");
        this.creadoEn = Objects.requireNonNull(creadoEn, "creadoEn");
        this.actualizadoEn = Objects.requireNonNull(actualizadoEn, "actualizadoEn");
        this.grupoFirmaCompleta = grupoFirmaCompleta;
        this.version = version;
        this.motivoRechazo = motivoRechazo;
        this.usuarioLiberacionId = usuarioLiberacionId;
        this.liberadaEn = liberadaEn;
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
                completa ? evaluacion.grupo() : grupoFirmaCompleta, version + 1, motivoRechazo, usuarioLiberacionId,
                liberadaEn);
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

    /**
     * Validaciones locales de la liberación (spec HU-05), sin llamar al core, en este orden: estado (FIRMADA y sin
     * cargo iniciado) → fecha vencida → corte de las 16:00 de hoy (RN-16). Una fecha futura se libera a cualquier
     * hora (RN-17).
     */
    public Optional<RechazoLiberacion> rechazoDeLiberacion(Instant ahora) {
        if (estado != EstadoOperacion.FIRMADA || estadoCargo != EstadoCargo.SIN_CARGO) {
            return Optional.of(RechazoLiberacion.de(CodigoRechazoLiberacion.ESTADO_INVALIDO));
        }
        ZonedDateTime enChile = ahora.atZone(ZONA_CHILE);
        LocalDate fecha = datos.fechaCurse().valor();
        if (fecha.isBefore(enChile.toLocalDate())) {
            return Optional.of(new RechazoLiberacion(CodigoRechazoLiberacion.ESTADO_INVALIDO,
                    RechazoFirma.FECHA_VENCIDA));
        }
        if (fecha.isEqual(enChile.toLocalDate()) && !enChile.toLocalTime().isBefore(CORTE)) {
            return Optional.of(RechazoLiberacion.de(CodigoRechazoLiberacion.CORTE_HORARIO));
        }
        return Optional.empty();
    }

    /** Fecha de curse = hoy en Chile: cargo inmediato. Si es futura, el cargo queda programado (RN-17). */
    public boolean requiereCargoInmediato(Instant ahora) {
        return datos.fechaCurse().valor().isEqual(ahora.atZone(ZONA_CHILE).toLocalDate());
    }

    /** RN-17: fecha futura → LIBERADA con cargo PENDIENTE (lo ejecutaría HU-09 a las 08:00 del día de curse). */
    public Liberacion liberarConCargoPendiente(UUID usuarioId, Instant ahora) {
        exigir(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO);
        Instant momento = ahora.truncatedTo(ChronoUnit.MICROS);
        var liberada = conLiberacion(EstadoOperacion.LIBERADA, EstadoCargo.PENDIENTE, null, usuarioId, momento,
                momento);
        return new Liberacion(liberada, evento(TipoEvento.LIBERACION, EstadoOperacion.LIBERADA, usuarioId,
                "CARGO_PENDIENTE", momento));
    }

    /**
     * Antes de llamar al core: FIRMADA / EN_PROCESO, con quién libera y cuándo. Es un estado de cargo, no de
     * negocio: no hay evento. Con el control de versión, dos liberaciones concurrentes no llegan las dos al core.
     */
    public Liberacion iniciarCargo(UUID usuarioId, Instant ahora) {
        exigir(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO);
        Instant momento = ahora.truncatedTo(ChronoUnit.MICROS);
        return new Liberacion(conLiberacion(EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO, null, usuarioId, momento,
                momento), null);
    }

    /** La petición al core no salió (o el 404 dice que no hubo cargo): vuelve a FIRMADA / SIN_CARGO, liberable. */
    public Liberacion volverASinCargo(Instant ahora) {
        exigir(EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO);
        return new Liberacion(conLiberacion(EstadoOperacion.FIRMADA, EstadoCargo.SIN_CARGO, null, null, null,
                ahora.truncatedTo(ChronoUnit.MICROS)), null);
    }

    /** Cargo OK en el core: LIBERADA / APLICADO. */
    public Liberacion aplicarCargo(Instant ahora) {
        exigir(EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO);
        Instant momento = ahora.truncatedTo(ChronoUnit.MICROS);
        var liberada = conLiberacion(EstadoOperacion.LIBERADA, EstadoCargo.APLICADO, null, usuarioLiberacionId,
                liberadaEn, momento);
        return new Liberacion(liberada, evento(TipoEvento.LIBERACION, EstadoOperacion.LIBERADA, usuarioLiberacionId,
                "CARGO_APLICADO", momento));
    }

    /**
     * El core rechazó o no confirmó el cargo (RN-18, RN-19): RECHAZADA con el motivo. Saldo o bloqueo → RECHAZADO;
     * timeout → REVERSADO (decisión 6), o EN_PROCESO si la reversa también falló (decisión 5).
     */
    public Liberacion rechazarPorCore(MotivoRechazoCore motivo, EstadoCargo cargo, Instant ahora) {
        exigir(EstadoOperacion.FIRMADA, EstadoCargo.EN_PROCESO);
        boolean valido = motivo == MotivoRechazoCore.TIMEOUT_CORE
                ? cargo == EstadoCargo.REVERSADO || cargo == EstadoCargo.EN_PROCESO
                : cargo == EstadoCargo.RECHAZADO;
        if (!valido) {
            throw new IllegalArgumentException("Estado de cargo " + cargo + " no corresponde al motivo " + motivo);
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.MICROS);
        var rechazada = conLiberacion(EstadoOperacion.RECHAZADA, cargo, motivo, usuarioLiberacionId, liberadaEn,
                momento);
        return new Liberacion(rechazada, evento(TipoEvento.RECHAZO_CORE, EstadoOperacion.RECHAZADA,
                usuarioLiberacionId, motivo.name(), momento));
    }

    /** Mensaje de la anulación cuando la operación tiene un cargo iniciado (nota de HU-05). */
    public static final String CARGO_EN_CURSO = "La operación tiene un cargo en curso";

    /**
     * Validaciones de la anulación (HU-07, RN-20), en este orden: estado (REGISTRADA, FIRMA_PARCIAL o FIRMADA) →
     * cargo SIN_CARGO → fecha de curse desde hoy en Chile (D3). No hay corte horario (E6).
     */
    public Optional<String> rechazoDeAnulacion(Instant ahora) {
        if (estado != EstadoOperacion.REGISTRADA && estado != EstadoOperacion.FIRMA_PARCIAL
                && estado != EstadoOperacion.FIRMADA) {
            return Optional.of("La operación está " + legible(estado) + " y no se puede anular");
        }
        if (estadoCargo != EstadoCargo.SIN_CARGO) {
            return Optional.of(CARGO_EN_CURSO);
        }
        if (datos.fechaCurse().valor().isBefore(ahora.atZone(ZONA_CHILE).toLocalDate())) {
            return Optional.of(RechazoFirma.FECHA_VENCIDA);
        }
        return Optional.empty();
    }

    /**
     * Anula la operación (RN-20): ANULADA, versión + 1 y el evento ANULACION con quién la anuló. Conserva el cargo,
     * el grupo y los datos de liberación.
     *
     * @throws IllegalStateException si la operación no es anulable
     */
    public Anulacion anular(UUID usuarioId, Instant ahora) {
        rechazoDeAnulacion(ahora).ifPresent(motivo -> {
            throw new IllegalStateException("La operación " + id + " no se puede anular: " + motivo);
        });
        Instant momento = ahora.truncatedTo(ChronoUnit.MICROS);
        var anulada = new Operacion(id, numero, datos, EstadoOperacion.ANULADA, estadoCargo, creadoEn, momento,
                grupoFirmaCompleta, version + 1, motivoRechazo, usuarioLiberacionId, liberadaEn);
        return new Anulacion(anulada, evento(TipoEvento.ANULACION, EstadoOperacion.ANULADA,
                Objects.requireNonNull(usuarioId, "usuarioId"), null, momento));
    }

    /** Detalle del evento CADUCIDAD de una LIBERADA cuyo cargo programado no llegó a ejecutarse (HU-08, P4). */
    public static final String CARGO_NO_EJECUTADO = "CARGO_NO_EJECUTADO";

    /**
     * RN-21 (HU-08): caduca con fecha de curse hoy o anterior en Chile (P3), si está REGISTRADA, FIRMA_PARCIAL o
     * FIRMADA sin cargo, o LIBERADA con el cargo programado sin ejecutar (D5). Una FIRMADA con el cargo EN_PROCESO
     * no caduca (P2): queda para la conciliación.
     */
    public boolean esCaducable(Instant ahora) {
        if (datos.fechaCurse().valor().isAfter(ahora.atZone(ZONA_CHILE).toLocalDate())) {
            return false;
        }
        boolean sinLiberar = (estado == EstadoOperacion.REGISTRADA || estado == EstadoOperacion.FIRMA_PARCIAL
                || estado == EstadoOperacion.FIRMADA) && estadoCargo == EstadoCargo.SIN_CARGO;
        boolean liberadaSinCargo = estado == EstadoOperacion.LIBERADA && estadoCargo == EstadoCargo.PENDIENTE;
        return sinLiberar || liberadaSinCargo;
    }

    /**
     * Caduca la operación (RN-21): CADUCADA, versión + 1 y el evento CADUCIDAD sin usuario (lo genera el job). Con
     * LIBERADA/PENDIENTE, el cargo pasa a SIN_CARGO (P1) y el evento lleva CARGO_NO_EJECUTADO (P4). Conserva el
     * grupo y los datos de liberación.
     *
     * @throws IllegalStateException si la operación no es caducable
     */
    public Caducidad caducar(Instant ahora) {
        if (!esCaducable(ahora)) {
            throw new IllegalStateException("La operación " + id + " no es caducable: " + estado + "/" + estadoCargo);
        }
        Instant momento = ahora.truncatedTo(ChronoUnit.MICROS);
        boolean liberada = estado == EstadoOperacion.LIBERADA;
        var caducada = new Operacion(id, numero, datos, EstadoOperacion.CADUCADA,
                liberada ? EstadoCargo.SIN_CARGO : estadoCargo, creadoEn, momento, grupoFirmaCompleta, version + 1,
                motivoRechazo, usuarioLiberacionId, liberadaEn);
        return new Caducidad(caducada, evento(TipoEvento.CADUCIDAD, EstadoOperacion.CADUCADA, null,
                liberada ? CARGO_NO_EJECUTADO : null, momento));
    }

    /** Estado como se lee en los mensajes al usuario: "Liberada", "Firma parcial". */
    static String legible(EstadoOperacion estado) {
        String texto = estado.name().replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
    }

    private void exigir(EstadoOperacion estadoEsperado, EstadoCargo cargoEsperado) {
        if (estado != estadoEsperado || estadoCargo != cargoEsperado) {
            throw new IllegalStateException("La operación " + id + " está en " + estado + "/" + estadoCargo
                    + "; se esperaba " + estadoEsperado + "/" + cargoEsperado);
        }
    }

    private Operacion conLiberacion(EstadoOperacion nuevo, EstadoCargo cargo, MotivoRechazoCore motivo,
            UUID usuarioId, Instant liberada, Instant momento) {
        return new Operacion(id, numero, datos, nuevo, cargo, creadoEn, momento, grupoFirmaCompleta, version + 1,
                motivo, usuarioId, liberada);
    }

    private EventoHistorial evento(TipoEvento tipo, EstadoOperacion nuevo, UUID usuarioId, String detalle,
            Instant momento) {
        return new EventoHistorial(UUID.randomUUID(), id, estado, nuevo, tipo, usuarioId, detalle, momento);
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
    public MotivoRechazoCore motivoRechazo() { return motivoRechazo; }
    public UUID usuarioLiberacionId() { return usuarioLiberacionId; }
    public Instant liberadaEn() { return liberadaEn; }
}
