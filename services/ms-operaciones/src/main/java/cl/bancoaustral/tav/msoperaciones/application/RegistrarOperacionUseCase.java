package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.BancoConsultado;
import cl.bancoaustral.tav.msoperaciones.application.port.out.BancosPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CalendarioPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.CuentasPort;
import cl.bancoaustral.tav.msoperaciones.application.port.out.OperacionRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.BancoNoParticipaException;
import cl.bancoaustral.tav.msoperaciones.domain.CuentaNoPerteneceException;
import cl.bancoaustral.tav.msoperaciones.domain.DatosRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.FechaNoHabilException;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;

/**
 * Registro de una transferencia (HU-03, RN-01 a RN-07). Orden de las validaciones (spec):
 * <ol>
 *   <li>funcionalidad REGISTRAR (403);</li>
 *   <li>formato y rango de los campos (400, todos juntos);</li>
 *   <li>reglas locales de negocio: corte de las 16:00 y cuenta abono igual a la cargo (422);</li>
 *   <li>día hábil (ms-feriados), banco LBTR (ms-bancos) y cuenta de la empresa (core), en ese orden: si uno
 *       falla, no se llama a los siguientes;</li>
 *   <li>si no se agotó el presupuesto de tiempo, operación + historial en una transacción.</li>
 * </ol>
 */
public class RegistrarOperacionUseCase {

    public static final String FUNCIONALIDAD = "REGISTRAR";

    private final CalendarioPort calendario;
    private final BancosPort bancos;
    private final CuentasPort cuentas;
    private final OperacionRepositoryPort operaciones;
    private final Clock reloj;
    private final Duration presupuesto;

    /**
     * @param presupuesto tiempo máximo entre el inicio del registro y el guardado. Debe ser menor que el timeout del
     *     BFF: si las consultas remotas tardan más, no se guarda (el BFF ya respondió 503 y el usuario podría
     *     reintentar, creando un duplicado sin saberlo).
     */
    public RegistrarOperacionUseCase(CalendarioPort calendario, BancosPort bancos, CuentasPort cuentas,
            OperacionRepositoryPort operaciones, Clock reloj, Duration presupuesto) {
        this.calendario = calendario;
        this.bancos = bancos;
        this.cuentas = cuentas;
        this.operaciones = operaciones;
        this.reloj = reloj;
        this.presupuesto = presupuesto;
    }

    /** Paso 1, separado para que la capa web lo aplique antes de leer el cuerpo de la solicitud. */
    public void autorizar(Solicitante solicitante) {
        if (!solicitante.puede(FUNCIONALIDAD)) {
            throw new SinFuncionalidadException(FUNCIONALIDAD);
        }
    }

    public Operacion ejecutar(Solicitante solicitante, SolicitudRegistro solicitud) {
        autorizar(solicitante);
        Instant inicio = reloj.instant();
        ZonedDateTime ahora = ZonedDateTime.ofInstant(inicio, reloj.getZone());
        CamposRegistro c = ValidadorRegistro.validar(solicitud, ahora.toLocalDate());

        Operacion.validarCorteHorario(c.fechaCurse(), ahora);
        Operacion.validarCuentaAbono(c.cuentaCargo(), c.bancoAbonoCodigo(), c.cuentaAbono());

        if (!calendario.esHabil(c.fechaCurse().valor())) {
            throw new FechaNoHabilException();
        }
        BancoConsultado banco = bancos.consultar(c.bancoAbonoCodigo())
                .filter(BancoConsultado::participaEnLbtr)
                .orElseThrow(BancoNoParticipaException::new);
        if (!cuentas.cuentasDe(solicitante.empresaRut()).contains(c.cuentaCargo())) {
            throw new CuentaNoPerteneceException();
        }

        var datos = new DatosRegistro(solicitante.empresaId(), solicitante.empresaRut(), solicitante.usuarioId(),
                c.cuentaCargo(), c.rutBeneficiario(), c.nombreBeneficiario(), c.bancoAbonoCodigo(), banco.nombre(),
                c.cuentaAbono(), c.monto(), c.fechaCurse(), c.glosa());
        if (Duration.between(inicio, reloj.instant()).compareTo(presupuesto) > 0) {
            throw new ServicioNoDisponibleException("ms-operaciones (plazo del registro agotado)");
        }
        Operacion operacion = Operacion.registrar(datos, reloj);
        return operaciones.registrar(operacion, operacion.eventoRegistro());
    }
}
