package cl.bancoaustral.tav.msoperaciones;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Reloj ajustable de los IT (sin hora real): siempre en la zona de Chile. */
public class RelojDePrueba extends Clock {

    public static final ZoneId CHILE = ZoneId.of("America/Santiago");

    private volatile Instant ahora;

    public RelojDePrueba(LocalDateTime enChile) {
        fijar(enChile);
    }

    public void fijar(LocalDateTime enChile) {
        this.ahora = enChile.atZone(CHILE).toInstant();
    }

    /** Un instante exacto: para las horas ambiguas del cambio de hora (HU-08). */
    public void fijar(Instant instante) {
        this.ahora = instante;
    }

    @Override
    public ZoneId getZone() {
        return CHILE;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return Clock.fixed(ahora, zone);
    }

    @Override
    public Instant instant() {
        return ahora;
    }
}
