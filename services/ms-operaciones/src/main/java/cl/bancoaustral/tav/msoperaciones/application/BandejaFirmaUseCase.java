package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.FirmaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.time.Clock;
import java.util.List;

/**
 * Bandeja de firma (HU-04): lo que el usuario puede firmar ahora. REGISTRADA y FIRMA_PARCIAL de la empresa activa,
 * sin las vencidas ni las de hoy desde las 16:00 (decisión 1) y sin las que el usuario ya firmó (decisión 2).
 */
public class BandejaFirmaUseCase {

    private final FirmaRepositoryPort repositorio;
    private final Clock reloj;

    public BandejaFirmaUseCase(FirmaRepositoryPort repositorio, Clock reloj) {
        this.repositorio = repositorio;
        this.reloj = reloj;
    }

    public List<Operacion> ejecutar(SolicitanteFirma solicitante) {
        if (!solicitante.puedeFirmar()) {
            throw new SinFuncionalidadException(FirmarLoteUseCase.FUNCIONALIDAD);
        }
        return repositorio.bandejaFirma(solicitante.empresaId(), solicitante.usuarioId(),
                Operacion.primeraFechaFirmable(reloj.instant()));
    }
}
