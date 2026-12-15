package cl.bancoaustral.tav.msusuarios.application;

import cl.bancoaustral.tav.msusuarios.application.port.out.CifradoPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.GeneradorSemillaPort;
import cl.bancoaustral.tav.msusuarios.application.port.out.SemillaTotpRepositoryPort;
import cl.bancoaustral.tav.msusuarios.domain.SemillaIlegibleException;

/**
 * Demo (perfiles local/demo): da semilla a los apoderados activos que no tienen una utilizable. TOTP_CIPHER_KEY es
 * aleatoria por instalación, así que las semillas no pueden venir en la semilla SQL; si la clave cambia, las que ya no
 * se descifran se regeneran (spec HU-10).
 */
public class AprovisionarSemillasUseCase {

    private final SemillaTotpRepositoryPort semillas;
    private final CifradoPort cifrado;
    private final GeneradorSemillaPort generador;

    public AprovisionarSemillasUseCase(SemillaTotpRepositoryPort semillas, CifradoPort cifrado,
            GeneradorSemillaPort generador) {
        this.semillas = semillas;
        this.cifrado = cifrado;
        this.generador = generador;
    }

    /** @return cuántas semillas se generaron */
    public int ejecutar() {
        int generadas = 0;
        for (var candidato : semillas.candidatosATokenVirtual()) {
            if (!utilizable(candidato)) {
                semillas.guardarSemilla(candidato.usuarioId(), cifrado.cifrar(generador.nueva(), candidato.usuarioId()));
                generadas++;
            }
        }
        return generadas;
    }

    private boolean utilizable(SemillaTotpRepositoryPort.EstadoTotp.DeUsuario candidato) {
        if (candidato.semillaCifrada() == null) {
            return false;
        }
        try {
            cifrado.descifrar(candidato.semillaCifrada(), candidato.usuarioId());
            return true;
        } catch (SemillaIlegibleException e) {
            return false;
        }
    }
}
