package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.ErrorDeCampo;
import java.util.List;

/**
 * Solicitud de registro tal como llegó (readme §4, RegistroOperacionRequest), aún sin validar. La capa web
 * informa en {@code erroresDeTipo} los campos que llegaron con un tipo JSON incorrecto (p. ej. un monto en texto);
 * esos campos vienen nulos aquí y no se vuelven a evaluar.
 */
public record SolicitudRegistro(String cuentaCargo, String rutBeneficiario, String nombreBeneficiario,
        String bancoAbonoCodigo, String cuentaAbono, Long monto, String fechaCurse, String glosa,
        List<ErrorDeCampo> erroresDeTipo) {

    public SolicitudRegistro {
        erroresDeTipo = erroresDeTipo == null ? List.of() : List.copyOf(erroresDeTipo);
    }
}
