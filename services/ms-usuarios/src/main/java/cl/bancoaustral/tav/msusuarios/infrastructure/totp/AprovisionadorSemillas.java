package cl.bancoaustral.tav.msusuarios.infrastructure.totp;

import cl.bancoaustral.tav.msusuarios.application.AprovisionarSemillasUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Solo demo: semillas para los apoderados semilla al arrancar (spec HU-10). Corre cuando ya están creados los beans
 * (Flyway ya migró) y antes de que el servidor web escuche, así que ninguna petición llega sin semilla. En el log,
 * solo la cantidad.
 */
@Component
@Profile({"local", "demo"})
public class AprovisionadorSemillas implements SmartInitializingSingleton {

    private static final Logger LOG = LoggerFactory.getLogger(AprovisionadorSemillas.class);

    private final AprovisionarSemillasUseCase aprovisionar;

    public AprovisionadorSemillas(AprovisionarSemillasUseCase aprovisionar) {
        this.aprovisionar = aprovisionar;
    }

    @Override
    public void afterSingletonsInstantiated() {
        LOG.info("Semillas TOTP generadas: {}", aprovisionar.ejecutar());
    }
}
