import { z } from 'zod';
import { esFechaIso } from './fecha';
import type { ErrorCampo } from './problema';
import { normalizarRut } from './rut';

/**
 * Validación de RegistroOperacionRequest (readme §4, spec HU-03). Mismas reglas de campo que ms-operaciones; el
 * rango de la fecha, el día hábil y las reglas de negocio los valida el servicio. El mensaje de cada issue es el
 * código de error del campo. Los campos que no son del contrato se descartan (asignación masiva).
 */
export const MONTO_MAXIMO = 999_999_999_999_999;
const CUENTA = /^[0-9]{1,20}$/;
const BANCO = /^[0-9]{3}$/;

/** Con un solo error de uno de estos códigos, el codigo de primer nivel es ese (ejemplo de §4). */
const CODIGOS_DE_NEGOCIO = new Set([
  'RUT_INVALIDO',
  'MONTO_INVALIDO',
  'FECHA_FUERA_RANGO',
  'FECHA_NO_HABIL',
]);

const largo = (v: string) => [...v].length;
/** Caracteres de control (NUL, saltos de línea, tabuladores…): la misma regla que ms-operaciones. */
const CONTROL = /\p{Cc}/u;
const sinControl = (v: string | undefined) => v === undefined || !CONTROL.test(v);

/** Texto obligatorio: ausente, null o en blanco → OBLIGATORIO; otro tipo → VALOR_INVALIDO. */
const texto = () =>
  z
    .string({
      error: (iss) =>
        iss.input === undefined || iss.input === null ? 'OBLIGATORIO' : 'VALOR_INVALIDO',
    })
    .refine((v) => v.trim() !== '', { error: 'OBLIGATORIO', abort: true });

export const RegistroSchema = z.object({
  cuentaCargo: texto().refine((v) => CUENTA.test(v), { error: 'VALOR_INVALIDO' }),
  rutBeneficiario: texto().transform((v, ctx) => {
    const rut = normalizarRut(v);
    if (!rut) {
      ctx.addIssue({ code: 'custom', message: 'RUT_INVALIDO', input: v });
      return z.NEVER;
    }
    return rut;
  }),
  nombreBeneficiario: texto()
    .transform((v) => v.trim())
    .refine(sinControl, { error: 'VALOR_INVALIDO', abort: true })
    .refine((v) => largo(v) >= 2 && largo(v) <= 120, { error: 'LONGITUD_INVALIDA' }),
  bancoAbonoCodigo: texto().refine((v) => BANCO.test(v), { error: 'VALOR_INVALIDO' }),
  cuentaAbono: texto().refine((v) => CUENTA.test(v), { error: 'VALOR_INVALIDO' }),
  // JSON.parse ya convirtió el texto: 120000000.0 y 1e3 llegan como enteros y se reenvían normalizados
  // (120000000, 1000). ms-operaciones, que recibe el JSON del BFF, rechaza esas formas si se le llama directo.
  monto: z
    .number({
      error: (iss) =>
        iss.input === undefined || iss.input === null ? 'OBLIGATORIO' : 'MONTO_INVALIDO',
    })
    .refine((v) => Number.isSafeInteger(v) && v >= 1 && v <= MONTO_MAXIMO, {
      error: 'MONTO_INVALIDO',
    }),
  fechaCurse: texto().refine((v) => esFechaIso(v), { error: 'VALOR_INVALIDO' }),
  glosa: z
    .string({ error: 'VALOR_INVALIDO' })
    .nullish()
    .transform((v) => (v == null || v.trim() === '' ? undefined : v.trim()))
    .refine(sinControl, { error: 'VALOR_INVALIDO', abort: true })
    .refine((v) => v === undefined || largo(v) <= 100, { error: 'LONGITUD_INVALIDA' }),
});

export type RegistroOperacion = z.infer<typeof RegistroSchema>;

export type ResultadoValidacion =
  { ok: true; datos: RegistroOperacion } | { ok: false; codigo: string; errores: ErrorCampo[] };

export function validarRegistro(cuerpo: unknown): ResultadoValidacion {
  const r = RegistroSchema.safeParse(cuerpo);
  if (r.success) return { ok: true, datos: r.data };
  const errores: ErrorCampo[] = [];
  for (const issue of r.error.issues) {
    const campo = issue.path.length > 0 ? String(issue.path[0]) : 'body';
    // Un error por campo: el primero que falla
    if (!errores.some((e) => e.campo === campo)) {
      errores.push({ campo, codigo: campo === 'body' ? 'VALOR_INVALIDO' : issue.message });
    }
  }
  return { ok: false, codigo: codigoPrincipal(errores), errores };
}

export function codigoPrincipal(errores: ErrorCampo[]): string {
  return errores.length === 1 && CODIGOS_DE_NEGOCIO.has(errores[0]!.codigo)
    ? errores[0]!.codigo
    : 'SOLICITUD_INVALIDA';
}
