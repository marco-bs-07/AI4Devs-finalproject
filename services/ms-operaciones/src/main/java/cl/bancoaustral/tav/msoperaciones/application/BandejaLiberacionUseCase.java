package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort.SaldoCuenta;
import cl.bancoaustral.tav.msoperaciones.application.port.out.LiberacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Bandeja de liberación (HU-05): FIRMADAS sin cargo iniciado de la empresa activa y no vencidas (decisión 3). Desde
 * las 16:00 las de hoy aparecen, pero no son liberables. Los saldos son informativos (S4): si el core no responde,
 * la bandeja se muestra igual sin ellos.
 */
public class BandejaLiberacionUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(BandejaLiberacionUseCase.class);

    private final LiberacionRepositoryPort repositorio;
    private final CuentasPort cuentas;
    private final Clock reloj;

    public BandejaLiberacionUseCase(LiberacionRepositoryPort repositorio, CuentasPort cuentas, Clock reloj) {
        this.repositorio = repositorio;
        this.cuentas = cuentas;
        this.reloj = reloj;
    }

    public BandejaLiberacion ejecutar(SolicitanteLiberacion solicitante) {
        if (!solicitante.puedeLiberar()) {
            throw new SinFuncionalidadException(SolicitanteLiberacion.FUNCIONALIDAD);
        }
        Instant ahora = reloj.instant();
        var enChile = ahora.atZone(Operacion.ZONA_CHILE);
        var operaciones = repositorio.bandeja(solicitante.empresaId(), enChile.toLocalDate()).stream()
                .map(o -> new BandejaLiberacion.Liberable(o, o.rechazoDeLiberacion(ahora).isEmpty()))
                .toList();
        boolean corte = !enChile.toLocalTime().isBefore(Operacion.CORTE);
        return new BandejaLiberacion(corte, saldos(solicitante), operaciones);
    }

    private List<SaldoCuenta> saldos(SolicitanteLiberacion solicitante) {
        try {
            return cuentas.saldosDe(solicitante.empresaRut());
        } catch (RuntimeException e) {
            LOG.warn("Saldos no disponibles para la bandeja de liberación: {}", e.getClass().getSimpleName());
            return null;
        }
    }
}
