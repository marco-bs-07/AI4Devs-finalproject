package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CaducidadRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CaducidadRepositoryPort.ConflictoDeVersionException;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Caducidad automática de las 23:30 (HU-08, RN-21). La invoca el job, sin usuario ni autorización. Usa un único
 * instante para toda la corrida, procesa cada operación en su propia transacción y, ante un conflicto de versión,
 * relee una vez (patrón de HU-05 y HU-07). Una falla en una operación no detiene a las demás (E8).
 */
public class CaducarOperacionesUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(CaducarOperacionesUseCase.class);

    private enum Desenlace { CADUCADA, OMITIDA }

    private final CaducidadRepositoryPort repositorio;
    private final Clock reloj;

    public CaducarOperacionesUseCase(CaducidadRepositoryPort repositorio, Clock reloj) {
        this.repositorio = repositorio;
        this.reloj = reloj;
    }

    /**
     * Caduca las candidatas de hoy y las rezagadas.
     *
     * @throws RuntimeException si falla la lectura de candidatas (el job la registra y no la propaga)
     */
    public ResultadoCaducidad ejecutar() {
        Instant ahora = reloj.instant();
        LocalDate hoy = ahora.atZone(Operacion.ZONA_CHILE).toLocalDate();
        List<UUID> candidatas = repositorio.candidatas(hoy);
        int caducadas = 0;
        int omitidas = 0;
        int fallidas = 0;
        for (UUID id : candidatas) {
            try {
                if (caducar(id, ahora) == Desenlace.CADUCADA) {
                    caducadas++;
                } else {
                    omitidas++;
                }
            } catch (RuntimeException e) {
                fallidas++;
                LOG.error("No se pudo caducar la operación {}: {}", id, e.toString());
            }
        }
        return new ResultadoCaducidad(caducadas, omitidas, fallidas);
    }

    private Desenlace caducar(UUID id, Instant ahora) {
        for (int intento = 0; intento < 2; intento++) {
            Optional<Operacion> leida = repositorio.buscar(id);
            if (leida.isEmpty()) {
                LOG.info("Operación {} omitida en la caducidad: ya no existe", id);
                return Desenlace.OMITIDA;
            }
            Operacion operacion = leida.get();
            if (!operacion.esCaducable(ahora)) {
                LOG.info("Operación {} (N° {}) omitida en la caducidad: está {}/{}", id, operacion.numero(),
                        operacion.estado(), operacion.estadoCargo());
                return Desenlace.OMITIDA;
            }
            try {
                repositorio.guardar(operacion.caducar(ahora), operacion.version());
                LOG.info("Operación {} (N° {}) caducada", id, operacion.numero());
                return Desenlace.CADUCADA;
            } catch (ConflictoDeVersionException e) {
                // otra transacción la cambió: se relee y se decide con el estado nuevo
            }
        }
        LOG.info("Operación {} omitida en la caducidad: siguió en conflicto tras el reintento", id);
        return Desenlace.OMITIDA;
    }
}
