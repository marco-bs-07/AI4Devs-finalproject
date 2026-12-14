package cl.bancoaustral.tav.msoperaciones.application;

import cl.bancoaustral.tav.msoperaciones.domain.FechaCurse;
import cl.bancoaustral.tav.msoperaciones.domain.Monto;
import cl.bancoaustral.tav.msoperaciones.domain.Rut;

/** Campos de la solicitud ya validados en formato y rango (paso 2 de la spec). */
public record CamposRegistro(String cuentaCargo, Rut rutBeneficiario, String nombreBeneficiario,
        String bancoAbonoCodigo, String cuentaAbono, Monto monto, FechaCurse fechaCurse, String glosa) {}
