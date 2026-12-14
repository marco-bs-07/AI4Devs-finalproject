package cl.bancoaustral.tav.msoperaciones.application;

/** El usuario no tiene la funcionalidad en la empresa activa (RN-07) → 403 SIN_FUNCIONALIDAD. */
public class SinFuncionalidadException extends RuntimeException {

    public SinFuncionalidadException(String funcionalidad) {
        super("Sin la funcionalidad " + funcionalidad + " en la empresa activa");
    }
}
