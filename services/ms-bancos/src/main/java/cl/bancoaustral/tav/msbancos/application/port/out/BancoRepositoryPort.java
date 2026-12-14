package cl.bancoaustral.tav.msbancos.application.port.out;

import cl.bancoaustral.tav.msbancos.domain.Banco;
import java.util.List;
import java.util.Optional;

public interface BancoRepositoryPort {

    /** Todos los bancos del catálogo (lista inmutable). El catálogo es pequeño. */
    List<Banco> todos();

    Optional<Banco> porCodigo(String codigo);
}
