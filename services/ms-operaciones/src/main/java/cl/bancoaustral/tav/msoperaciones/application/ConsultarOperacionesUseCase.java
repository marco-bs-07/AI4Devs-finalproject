package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.application.port.out.ConsultaRepositoryPort;
import cl.bancoaustral.tav.msoperaciones.domain.FiltroConsulta;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.util.Objects;
import java.util.UUID;

/**
 * Consulta de operaciones (HU-06): listado con filtros y detalle con firmas e historial, siempre acotados a la
 * empresa activa. Este servicio vuelve a validar CONSULTAR (RN-07). No modifica nada (RN-22).
 */
public class ConsultarOperacionesUseCase {

    private final ConsultaRepositoryPort repositorio;

    public ConsultarOperacionesUseCase(ConsultaRepositoryPort repositorio) {
        this.repositorio = Objects.requireNonNull(repositorio, "repositorio");
    }

    public void autorizar(SolicitanteConsulta solicitante) {
        if (!solicitante.puedeConsultar()) {
            throw new SinFuncionalidadException(SolicitanteConsulta.FUNCIONALIDAD);
        }
    }

    public Pagina<Operacion> listar(SolicitanteConsulta solicitante, FiltroConsulta filtro) {
        autorizar(solicitante);
        return repositorio.listar(solicitante.empresaId(), Objects.requireNonNull(filtro, "filtro"));
    }

    public DetalleOperacion detalle(SolicitanteConsulta solicitante, UUID operacionId) {
        autorizar(solicitante);
        if (operacionId == null) {
            throw new OperacionNoEncontradaException();
        }
        return repositorio.detalle(operacionId, solicitante.empresaId())
                .orElseThrow(OperacionNoEncontradaException::new);
    }
}
