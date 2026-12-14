package cl.bancoaustral.tav.msbancos.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.msbancos.application.port.out.BancoRepositoryPort;
import cl.bancoaustral.tav.msbancos.domain.Banco;
import cl.bancoaustral.tav.msbancos.domain.BancoNoEncontradoException;
import cl.bancoaustral.tav.msbancos.domain.Servicio;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ListarBancosUseCaseTest {

    static Banco banco(String codigo, String nombre, boolean vigente, boolean lbtr) {
        return new Banco(codigo, nombre, "1-9", vigente, Map.of(Servicio.LBTR, lbtr));
    }

    final BancoRepositoryPort repo = new BancoRepositoryPort() {
        public List<Banco> todos() {
            return List.of(banco("3", "banco Zeta", true, true), banco("1", "Ánfora Banco", true, true),
                    banco("2", "Banco Sur", true, false), banco("4", "Banco Norte", false, true));
        }

        public Optional<Banco> porCodigo(String codigo) {
            return todos().stream().filter(b -> b.codigo().equals(codigo)).findFirst();
        }
    };

    @Test
    void filtraLosQueOperanYOrdenaPorNombreEnEspanol() {
        assertThat(new ListarBancosUseCase(repo).ejecutar(Servicio.LBTR)).extracting(Banco::nombre)
                .containsExactly("Ánfora Banco", "banco Zeta");
    }

    @Test
    void consultarDevuelveAunqueNoEsteVigenteYFallaSiNoExiste() {
        var consultar = new ConsultarBancoUseCase(repo);

        assertThat(consultar.ejecutar("4").vigente()).isFalse();
        assertThatThrownBy(() -> consultar.ejecutar("999")).isInstanceOf(BancoNoEncontradoException.class);
    }
}
