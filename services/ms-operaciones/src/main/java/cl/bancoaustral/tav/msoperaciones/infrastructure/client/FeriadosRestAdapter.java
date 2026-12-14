package cl.bancoaustral.tav.msoperaciones.infrastructure.client;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CalendarioPort;
import cl.bancoaustral.tav.msoperaciones.domain.FechaFueraDeRangoException;
import java.time.LocalDate;

/** ms-feriados: GET /dias-habiles/{fecha} → {fecha, habil, motivo} (readme §2.2). */
public class FeriadosRestAdapter implements CalendarioPort {

    private final LlamadaRemota llamada;

    public FeriadosRestAdapter(LlamadaRemota llamada) {
        this.llamada = llamada;
    }

    @Override
    public boolean esHabil(LocalDate fecha) {
        return llamada.get("/dias-habiles/{fecha}", new Object[] {fecha.toString()}, r -> {
            if (r.estado() == 200 && r.cuerpo() != null && r.cuerpo().path("habil").isBoolean()) {
                return r.cuerpo().get("habil").booleanValue();
            }
            // El calendario no cubre la fecha (HU-11): para el usuario es una fecha fuera de rango
            if (r.estado() == 422 && r.cuerpo() != null
                    && "CALENDARIO_NO_DISPONIBLE".equals(r.cuerpo().path("codigo").asText())) {
                throw new FechaFueraDeRangoException();
            }
            throw llamada.inesperada(r);
        });
    }
}
