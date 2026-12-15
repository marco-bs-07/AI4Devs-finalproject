import { comoObjeto, operacionIdsDe, problemaLoteInvalido } from './firma';
import type { Problema } from './problema';

/**
 * Validación de LoteLiberacionRequest (readme §4, spec HU-05): solo el lote. La liberación no exige TOTP (RN-15):
 * un `codigoTotp` u otro campo del cuerpo se ignora.
 */
export type ResultadoValidacionLoteLiberacion =
  { ok: true; operacionIds: string[] } | { ok: false; problema: Problema };

export function validarLoteLiberacion(cuerpo: unknown): ResultadoValidacionLoteLiberacion {
  const operacionIds = operacionIdsDe(comoObjeto(cuerpo));
  return operacionIds
    ? { ok: true, operacionIds }
    : { ok: false, problema: problemaLoteInvalido() };
}
