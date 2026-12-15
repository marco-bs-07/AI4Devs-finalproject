package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;

/** Rechazo de la firma de una operación: el código y el mensaje para el usuario. */
public record RechazoFirma(CodigoRechazoFirma codigo, String mensaje) {

    public static final String FECHA_VENCIDA = "La fecha de curse ya pasó";

    public RechazoFirma {
        Objects.requireNonNull(codigo, "codigo");
        Objects.requireNonNull(mensaje, "mensaje");
    }

    public static RechazoFirma de(CodigoRechazoFirma codigo) {
        return new RechazoFirma(codigo, codigo.mensaje());
    }
}
