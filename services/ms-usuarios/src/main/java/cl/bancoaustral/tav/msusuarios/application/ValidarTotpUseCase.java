package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.CifradoPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.SemillaTotpRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.SemillaIlegibleException;
import cl.bancoaustral.tav.msusuarios.domain.Totp;
import java.time.Clock;
import java.util.UUID;

/**
 * POST /usuarios/{id}/totp/validar (RN-15): ventana ±1 y antirreplay. Un código válido se consume registrando su paso
 * con un UPDATE condicional, así que dos validaciones simultáneas del mismo código no pueden ganar las dos.
 * Sin semilla o con una semilla ilegible, el código es inválido (nunca un error).
 */
public class ValidarTotpUseCase {

    private final SemillaTotpRepositoryPort semillas;
    private final CifradoPort cifrado;
    private final Clock reloj;

    public ValidarTotpUseCase(SemillaTotpRepositoryPort semillas, CifradoPort cifrado, Clock reloj) {
        this.semillas = semillas;
        this.cifrado = cifrado;
        this.reloj = reloj;
    }

    public boolean ejecutar(UUID usuarioId, String codigo) {
        var estado = semillas.estado(usuarioId).filter(e -> e.semillaCifrada() != null);
        if (estado.isEmpty()) {
            return false;
        }
        byte[] semilla;
        try {
            semilla = cifrado.descifrar(estado.get().semillaCifrada(), usuarioId);
        } catch (SemillaIlegibleException e) {
            return false;
        }
        return Totp.validar(semilla, codigo, reloj.instant(), estado.get().ultimoPaso())
                .map(paso -> semillas.registrarPaso(usuarioId, paso))
                .orElse(false);
    }
}
