package cl.bancoaustral.tav.msoperaciones.application.port.out;

/** Banco según ms-bancos (GET /bancos/{codigo}), con su habilitación en LBTR. */
public record BancoConsultado(String codigo, String nombre, boolean vigente, boolean lbtrHabilitado) {

    /** Participa en LBTR si está vigente y tiene el servicio LBTR habilitado (HU-11). */
    public boolean participaEnLbtr() {
        return vigente && lbtrHabilitado;
    }
}
