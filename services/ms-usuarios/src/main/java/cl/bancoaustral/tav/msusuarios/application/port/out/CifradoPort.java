package cl.bancoaustral.tav.msusuarios.application.port.out;

import cl.bancoaustral.tav.msusuarios.domain.SemillaIlegibleException;
import java.util.UUID;

/** Cifrado autenticado de las semillas (AES-256-GCM). El usuario va como dato asociado: no se pueden intercambiar. */
public interface CifradoPort {

    byte[] cifrar(byte[] claro, UUID usuarioId);

    /** @throws SemillaIlegibleException si la clave, el usuario o los datos no coinciden */
    byte[] descifrar(byte[] cifrado, UUID usuarioId);
}
