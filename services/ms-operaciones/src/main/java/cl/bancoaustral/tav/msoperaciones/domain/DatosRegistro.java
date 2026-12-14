package cl.bancoaustral.tav.msoperaciones.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Datos ya validados para registrar una operación. La empresa y el usuario salen del JWT interno, nunca del
 * cuerpo de la solicitud; el nombre del banco sale de ms-bancos.
 */
public record DatosRegistro(UUID empresaId, Rut rutEmpresa, UUID usuarioId, String cuentaCargo, Rut rutBeneficiario,
        String nombreBeneficiario, String bancoAbonoCodigo, String bancoAbonoNombre, String cuentaAbono, Monto monto,
        FechaCurse fechaCurse, String glosa) {

    public DatosRegistro {
        Objects.requireNonNull(empresaId, "empresaId");
        Objects.requireNonNull(rutEmpresa, "rutEmpresa");
        Objects.requireNonNull(usuarioId, "usuarioId");
        Objects.requireNonNull(cuentaCargo, "cuentaCargo");
        Objects.requireNonNull(rutBeneficiario, "rutBeneficiario");
        Objects.requireNonNull(nombreBeneficiario, "nombreBeneficiario");
        Objects.requireNonNull(bancoAbonoCodigo, "bancoAbonoCodigo");
        Objects.requireNonNull(bancoAbonoNombre, "bancoAbonoNombre");
        Objects.requireNonNull(cuentaAbono, "cuentaAbono");
        Objects.requireNonNull(monto, "monto");
        Objects.requireNonNull(fechaCurse, "fechaCurse");
    }
}
