package cl.bancoaustral.tav.msusuarios.infrastructure.totp;

import cl.bancoaustral.tav.msusuarios.application.AprovisionarSemillasUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Solo demo: semillas para los apoderados semilla al arrancar (spec HU-10). En el log, solo la cantidad. */
@Component
@Profile({"local", "demo"})
public class AprovisionadorSemillas {

    private static final Logger LOG = LoggerFactory.getLogger(AprovisionadorSemillas.class);

    private final AprovisionarSemillasUseCase aprovisionar;

    public AprovisionadorSemillas(AprovisionarSemillasUseCase aprovisionar) {
        this.aprovisionar = aprovisionar;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void alArrancar() {
        LOG.info("Semillas TOTP generadas: {}", aprovisionar.ejecutar());
    }
}
