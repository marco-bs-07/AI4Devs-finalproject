package cl.bancoaustral.tav.simcorecuentas.infrastructure.config;

import cl.bancoaustral.tav.simcorecuentas.application.port.out.TransaccionPort;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Cada bloque corre en una transacción nueva (REQUIRES_NEW): un reintento nunca hereda una transacción abortada. */
@Component
class TransaccionAdapter implements TransaccionPort {

    private final TransactionTemplate plantilla;

    TransaccionAdapter(PlatformTransactionManager transacciones) {
        this.plantilla = new TransactionTemplate(transacciones);
        this.plantilla.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public <T> T ejecutar(Supplier<T> bloque) {
        return plantilla.execute(estado -> bloque.get());
    }
}
