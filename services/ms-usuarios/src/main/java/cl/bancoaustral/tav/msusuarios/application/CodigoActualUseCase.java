package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.CifradoPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.SemillaTotpRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.CodigoTotp;
import cl.bancoaustral.tav.msusuarios.domain.SemillaIlegibleException;
import cl.bancoaustral.tav.msusuarios.domain.Totp;
import cl.bancoaustral.tav.msusuarios.domain.TotpNoConfiguradoException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** GET /usuarios/{id}/totp/actual (solo perfil demo): el código vigente del token virtual. No lo consume. */
public class CodigoActualUseCase {

    private final SemillaTotpRepositoryPort semillas;
    private final CifradoPort cifrado;
    private final Clock reloj;

    public CodigoActualUseCase(SemillaTotpRepositoryPort semillas, CifradoPort cifrado, Clock reloj) {
        this.semillas = semillas;
        this.cifrado = cifrado;
        this.reloj = reloj;
    }

    public CodigoTotp ejecutar(UUID usuarioId) {
        var estado = semillas.estado(usuarioId)
                .filter(e -> e.semillaCifrada() != null)
                .orElseThrow(TotpNoConfiguradoException::new);
        byte[] semilla;
        try {
            semilla = cifrado.descifrar(estado.semillaCifrada(), usuarioId);
        } catch (SemillaIlegibleException e) {
            throw new TotpNoConfiguradoException();
        }
        Instant ahora = reloj.instant();
        return new CodigoTotp(Totp.codigo(semilla, Totp.paso(ahora)), Totp.segundosRestantes(ahora));
    }
}
