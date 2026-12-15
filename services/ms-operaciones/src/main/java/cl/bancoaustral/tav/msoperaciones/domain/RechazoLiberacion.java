package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;

/** Rechazo local de la liberación de una operación: el código y el mensaje para el usuario. */
public record RechazoLiberacion(CodigoRechazoLiberacion codigo, String mensaje) {

    public RechazoLiberacion {
        Objects.requireNonNull(codigo, "codigo");
        Objects.requireNonNull(mensaje, "mensaje");
    }

    public static RechazoLiberacion de(CodigoRechazoLiberacion codigo) {
        return new RechazoLiberacion(codigo, codigo.mensaje());
    }
}
