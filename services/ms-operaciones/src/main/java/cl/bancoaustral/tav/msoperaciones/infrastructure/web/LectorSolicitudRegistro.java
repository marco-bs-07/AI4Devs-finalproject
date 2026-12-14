package cl.bancoaustral.tav.msoperaciones.infrastructure.web;

import cl.bancoaustral.tav.msoperaciones.application.SolicitudRegistro;
import cl.bancoaustral.tav.msoperaciones.application.ValidadorRegistro;
import cl.bancoaustral.tav.msoperaciones.domain.ErrorDeCampo;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

/**
 * Convierte el JSON de RegistroOperacionRequest (readme §4) en una {@link SolicitudRegistro}. Solo mira los tipos
 * JSON: un texto donde va un número (o al revés) se informa como error del campo. Los campos que no son del
 * contrato (estado, numero, empresaId…) se ignoran: la empresa y el usuario salen del JWT (asignación masiva).
 */
final class LectorSolicitudRegistro {

    private LectorSolicitudRegistro() {}

    static SolicitudRegistro leer(JsonNode cuerpo) {
        List<ErrorDeCampo> errores = new ArrayList<>();
        return new SolicitudRegistro(
                texto(cuerpo, "cuentaCargo", errores),
                texto(cuerpo, "rutBeneficiario", errores),
                texto(cuerpo, "nombreBeneficiario", errores),
                texto(cuerpo, "bancoAbonoCodigo", errores),
                texto(cuerpo, "cuentaAbono", errores),
                monto(cuerpo, errores),
                texto(cuerpo, "fechaCurse", errores),
                texto(cuerpo, "glosa", errores),
                errores);
    }

    private static String texto(JsonNode cuerpo, String campo, List<ErrorDeCampo> errores) {
        JsonNode nodo = cuerpo.get(campo);
        if (nodo == null || nodo.isNull()) {
            return null;
        }
        if (!nodo.isTextual()) {
            errores.add(new ErrorDeCampo(campo, ValidadorRegistro.VALOR_INVALIDO));
            return null;
        }
        return nodo.textValue();
    }

    /** Entero JSON que cabe en un long. "100", 1.5 o 1e3 son MONTO_INVALIDO (spec: sin strings ni decimales). */
    private static Long monto(JsonNode cuerpo, List<ErrorDeCampo> errores) {
        JsonNode nodo = cuerpo.get("monto");
        if (nodo == null || nodo.isNull()) {
            return null;
        }
        if (!nodo.isIntegralNumber() || !nodo.canConvertToLong()) {
            errores.add(new ErrorDeCampo("monto", ValidadorRegistro.MONTO_INVALIDO));
            return null;
        }
        return nodo.longValue();
    }
}
