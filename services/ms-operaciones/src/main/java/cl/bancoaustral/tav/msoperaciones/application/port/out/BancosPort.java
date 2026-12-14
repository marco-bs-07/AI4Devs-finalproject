package cl.bancoaustral.tav.msoperaciones.application.port.out;

import java.util.Optional;

/** Catálogo de bancos (ms-bancos). */
public interface BancosPort {

    /**
     * @return el banco, o vacío si no existe (404).
     * @throws cl.bancoaustral.tav.msoperaciones.domain.ServicioNoDisponibleException si el servicio no responde
     */
    Optional<BancoConsultado> consultar(String codigo);
}
