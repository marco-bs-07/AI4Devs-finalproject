package cl.bancoaustral.tav.simcorecuentas.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.bancoaustral.tav.simcorecuentas.BasePostgresIT;
import cl.bancoaustral.tav.simcorecuentas.application.port.out.MovimientoRepositoryPort;
import cl.bancoaustral.tav.simcorecuentas.domain.Movimiento;
import cl.bancoaustral.tav.simcorecuentas.domain.MovimientoDuplicadoException;
import cl.bancoaustral.tav.simcorecuentas.domain.TipoMovimiento;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Hallazgos 3 y 7 de la revisión de HU-12a: solo el UNIQUE es "duplicado"; datos corruptos → error interno. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class IntegridadDatosIT extends BasePostgresIT {

    @Autowired MovimientoRepositoryPort movimientos;
    @Autowired PlatformTransactionManager transacciones;

    void registrarEnTransaccion(Movimiento m) {
        new TransactionTemplate(transacciones).executeWithoutResult(estado -> movimientos.registrar(m));
    }

    static Movimiento cargo(UUID id, long monto, long saldo) {
        return new Movimiento(UUID.randomUUID(), "0011223344", id, TipoMovimiento.CARGO, monto, saldo, Instant.now());
    }

    @Test
    void elUniqueDeIdempotenciaSeTraduceADuplicado() {
        UUID x = UUID.randomUUID();
        registrarEnTransaccion(cargo(x, 100, 1_999_999_900L));

        assertThatThrownBy(() -> registrarEnTransaccion(cargo(x, 100, 1_999_999_900L)))
                .isInstanceOf(MovimientoDuplicadoException.class);
    }

    @Test
    void otraViolacionNoEsDuplicadoNiDejaLaCuentaCompletaEnElLog(CapturedOutput salida) {
        assertThatThrownBy(() -> registrarEnTransaccion(cargo(UUID.randomUUID(), 0, 100)))
                .isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(MovimientoDuplicadoException.class)
                .hasNoCause()
                .hasMessageContaining("movimiento_monto_positivo");

        assertThat(salida.getAll()).contains("****3344").doesNotContain("0011223344");
    }

    @Test
    void unRutCorruptoEnLaBaseEsErrorInternoYNoUn400DelCliente() {
        jdbc.update("insert into cuenta (numero, rut_titular, saldo, estado) values ('0099999999', '76123456-1', 10, 'ACTIVA')");
        try {
            var r = post("/cargos", BasePostgresIT.cargo(UUID.randomUUID(), "0099999999", 1), tokenDeUsuario(),
                    JsonNode.class);

            assertThat(r.getStatusCode().value()).isEqualTo(500);
            assertThat(r.getBody().get("codigo").asText()).isEqualTo("ERROR_INTERNO");
        } finally {
            jdbc.update("delete from cuenta where numero = '0099999999'");
        }
    }
}
