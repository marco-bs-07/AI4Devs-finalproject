package cl.bancoaustral.tav.msbancos.application;

import cl.bancoaustral.tav.msbancos.application.port.out.BancoRepositoryPort;
import cl.bancoaustral.tav.msbancos.domain.Banco;
import cl.bancoaustral.tav.msbancos.domain.Servicio;
import java.text.Collator;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Bancos que operan en un servicio, ordenados por nombre en español (Collator es-CL, no la collation de la BD). */
public class ListarBancosUseCase {

    private static final Comparator<Banco> POR_NOMBRE = orden();

    private final BancoRepositoryPort bancos;

    public ListarBancosUseCase(BancoRepositoryPort bancos) {
        this.bancos = bancos;
    }

    public List<Banco> ejecutar(Servicio servicio) {
        return bancos.todos().stream().filter(b -> b.operaEn(servicio)).sorted(POR_NOMBRE).toList();
    }

    private static Comparator<Banco> orden() {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("es-CL"));
        collator.setStrength(Collator.SECONDARY);
        return Comparator.comparing(Banco::nombre, collator).thenComparing(Banco::codigo);
    }
}
