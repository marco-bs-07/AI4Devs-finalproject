package cl.bancoaustral.tav.simfirmaspoderes.application.port.out;

import cl.bancoaustral.tav.simfirmaspoderes.application.DetalleGrupo;
import cl.bancoaustral.tav.simfirmaspoderes.domain.GrupoPoder;
import java.util.List;

/** Solo lectura: el simulador no modifica los grupos (se cargan con la semilla). */
public interface GrupoPoderRepositoryPort {

    /** Grupos de la cuenta (vigentes y no vigentes), para la evaluación. */
    List<GrupoPoder> porCuenta(String cuenta);

    /** Grupos de la cuenta con los nombres de sus miembros, para la consulta. */
    List<DetalleGrupo> detallePorCuenta(String cuenta);
}
