package cl.bancoaustral.tav.comun.seguridad;

import java.util.Optional;

/**
 * Resultado de verificar un JWT interno: token de usuario (con contexto) o token de servicio
 * (sub=bff, sin usuario; solo válido para POST /usuarios/autenticar).
 */
public record TokenInternoVerificado(String sujeto, Optional<ContextoUsuario> contexto) {

    public static final String SUJETO_SERVICIO = "bff";

    public boolean esDeServicio() {
        return contexto.isEmpty();
    }
}
