package cl.bancoaustral.tav.msoperaciones.application.port.out;

import cl.bancoaustral.tav.msoperaciones.application.DetalleOperacion;
import cl.bancoaustral.tav.msoperaciones.application.Pagina;
import cl.bancoaustral.tav.msoperaciones.domain.FiltroConsulta;
import cl.bancoaustral.tav.msoperaciones.domain.Operacion;
import java.util.Optional;
import java.util.UUID;

/** Lectura de operaciones para la consulta (HU-06). Solo lectura (RN-22). */
public interface ConsultaRepositoryPort {

    /** Operaciones de la empresa que cumplen el filtro, por número descendente, con el total del filtro. */
    Pagina<Operacion> listar(UUID empresaId, FiltroConsulta filtro);

    /** La operación con sus firmas y su historial, solo si es de la empresa; vacío si no existe o es de otra. */
    Optional<DetalleOperacion> detalle(UUID operacionId, UUID empresaId);
}
