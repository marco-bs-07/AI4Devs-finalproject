package cl.bancoaustral.tav.msbancos.application;

import cl.bancoaustral.tav.msbancos.application.port.out.BancoRepositoryPort;
import cl.bancoaustral.tav.msbancos.domain.Banco;
import cl.bancoaustral.tav.msbancos.domain.BancoNoEncontradoException;

/** Detalle de un banco, aunque no esté vigente: quien llama decide (ms-operaciones en HU-03). */
public class ConsultarBancoUseCase {

    private final BancoRepositoryPort bancos;

    public ConsultarBancoUseCase(BancoRepositoryPort bancos) {
        this.bancos = bancos;
    }

    public Banco ejecutar(String codigo) {
        return bancos.porCodigo(codigo).orElseThrow(() -> new BancoNoEncontradoException(codigo));
    }
}
