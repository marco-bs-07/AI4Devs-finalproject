import { z } from 'zod';
import { problema, type Problema } from './problema';

/**
 * Validación de LoteFirmaRequest (readme §4, spec HU-04). Primero el lote y después el TOTP: un lote inválido
 * responde LOTE_INVALIDO aunque el código también lo sea, y en ningún caso se llega a validar (y gastar) el TOTP.
 */
export const MAXIMO_LOTE = 10;
/** Formato textual de un UUID (cualquier versión): ms-operaciones vuelve a validarlo. */
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const LoteSchema = z
  .array(z.string().regex(UUID))
  .min(1)
  .max(MAXIMO_LOTE)
  .refine((ids) => new Set(ids.map((i) => i.toLowerCase())).size === ids.length);

/** Texto de 6 dígitos (conserva los ceros a la izquierda). Un número JSON no vale: perdería esos ceros. */
const TotpSchema = z
  .string({
    error: (iss) =>
      iss.input === undefined || iss.input === null ? 'OBLIGATORIO' : 'VALOR_INVALIDO',
  })
  .refine((v) => v !== '', { error: 'OBLIGATORIO', abort: true })
  .refine((v) => /^[0-9]{6}$/.test(v), { error: 'VALOR_INVALIDO' });

export interface LoteFirma {
  operacionIds: string[];
  codigoTotp: string;
}

export type ResultadoValidacionLote =
  { ok: true; datos: LoteFirma } | { ok: false; problema: Problema };

/** El cuerpo como objeto (un cuerpo que no es objeto se trata como vacío). */
export const comoObjeto = (cuerpo: unknown): Record<string, unknown> =>
  (typeof cuerpo === 'object' && cuerpo !== null && !Array.isArray(cuerpo) ? cuerpo : {}) as Record<
    string,
    unknown
  >;

/** IDs de un lote de firma o de liberación: 1 a 10 UUID distintos (sin distinguir mayúsculas), o null. */
export function operacionIdsDe(objeto: Record<string, unknown>): string[] | null {
  const lote = LoteSchema.safeParse(objeto.operacionIds);
  return lote.success ? lote.data : null;
}

/** 400 LOTE_INVALIDO, común a la firma (HU-04) y la liberación (HU-05). */
export const problemaLoteInvalido = (): Problema =>
  problema(
    400,
    'LOTE_INVALIDO',
    'Lote inválido',
    `Seleccione entre 1 y ${MAXIMO_LOTE} operaciones distintas`,
    [{ campo: 'operacionIds', codigo: 'LOTE_INVALIDO' }],
  );

export function validarLoteFirma(cuerpo: unknown): ResultadoValidacionLote {
  const objeto = comoObjeto(cuerpo);
  const operacionIds = operacionIdsDe(objeto);
  if (!operacionIds) {
    return { ok: false, problema: problemaLoteInvalido() };
  }
  const totp = TotpSchema.safeParse(objeto.codigoTotp);
  if (!totp.success) {
    return {
      ok: false,
      problema: problema(
        400,
        'SOLICITUD_INVALIDA',
        'Solicitud inválida',
        'Revise la clave dinámica',
        [{ campo: 'codigoTotp', codigo: totp.error.issues[0]?.message ?? 'VALOR_INVALIDO' }],
      ),
    };
  }
  return { ok: true, datos: { operacionIds, codigoTotp: totp.data } };
}
