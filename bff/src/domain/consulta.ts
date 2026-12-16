import { esFechaIso } from './fecha';
import { problema, type ErrorCampo, type Problema } from './problema';

/**
 * Consulta de operaciones (spec HU-06). Validación de la query del listado y composición del detalle con los
 * nombres de los usuarios (decisión D2). ms-operaciones vuelve a validar el filtro.
 */
export const ESTADOS = [
  'REGISTRADA',
  'FIRMA_PARCIAL',
  'FIRMADA',
  'LIBERADA',
  'RECHAZADA',
  'ANULADA',
  'CADUCADA',
] as const;

export const TAMANO_MAXIMO = 50;
const RANGO_MAXIMO_DIAS = 366;
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ENTERO = /^-?\d{1,9}$/;

export const esUuid = (texto: string): boolean => UUID.test(texto);

export type FiltroConsulta = Partial<
  Record<'estado' | 'desde' | 'hasta' | 'pagina' | 'tamano', string>
>;

export type ResultadoValidacionFiltro =
  { ok: true; filtro: FiltroConsulta } | { ok: false; problema: Problema };

const dias = (desde: string, hasta: string) =>
  (Date.parse(`${hasta}T00:00:00Z`) - Date.parse(`${desde}T00:00:00Z`)) / 86_400_000;

/**
 * Parámetros conocidos del listado; los demás se ignoran. Un parámetro repetido (Express lo convierte en arreglo)
 * es inválido. Vacío = no informado.
 */
export function validarFiltroConsulta(query: Record<string, unknown>): ResultadoValidacionFiltro {
  const errores: ErrorCampo[] = [];
  const filtro: FiltroConsulta = {};
  const leer = (nombre: keyof FiltroConsulta, valido: (v: string) => boolean) => {
    const v = query[nombre];
    if (v === undefined || v === '') return;
    if (typeof v !== 'string' || !valido(v)) {
      errores.push({ campo: nombre, codigo: 'VALOR_INVALIDO' });
      return;
    }
    filtro[nombre] = v;
  };
  leer('estado', (v) => (ESTADOS as readonly string[]).includes(v));
  leer('desde', esFechaIso);
  leer('hasta', esFechaIso);
  leer('pagina', (v) => ENTERO.test(v) && Number(v) >= 0);
  leer('tamano', (v) => ENTERO.test(v) && Number(v) >= 1 && Number(v) <= TAMANO_MAXIMO);
  if (filtro.desde && filtro.hasta) {
    const d = dias(filtro.desde, filtro.hasta);
    if (d < 0 || d + 1 > RANGO_MAXIMO_DIAS)
      errores.push({ campo: 'hasta', codigo: 'RANGO_INVALIDO' });
  }
  if (errores.length > 0) {
    return {
      ok: false,
      problema: problema(
        400,
        'SOLICITUD_INVALIDA',
        'Solicitud inválida',
        'Revise los parámetros',
        errores,
      ),
    };
  }
  return { ok: true, filtro };
}

/** Usuario de la empresa según ms-usuarios. */
export interface UsuarioDeEmpresa {
  id: string;
  rut: string;
  nombre: string;
}

/** Quién hizo un paso: rut y nombre en null si ms-usuarios no respondió o el usuario no está en la lista. */
export interface UsuarioRef {
  id: string;
  rut: string | null;
  nombre: string | null;
}

/** Detalle tal como lo entrega ms-operaciones (solo ids de usuario). */
export interface DetalleServicio {
  usuarioRegistroId: string;
  usuarioLiberacionId: string | null;
  firmas: { usuarioId: string; rutFirmante: string; [k: string]: unknown }[];
  historial: { usuarioId: string | null; [k: string]: unknown }[];
  [k: string]: unknown;
}

/**
 * Reemplaza los ids de usuario por {id, rut, nombre} (decisión D2). Con `usuarios` null (ms-usuarios no respondió)
 * el detalle se entrega igual, sin nombres; en las firmas el RUT sale de `rutFirmante`. Los eventos sin usuario
 * (jobs) quedan con `usuario: null`.
 */
export function componerDetalle(detalle: DetalleServicio, usuarios: UsuarioDeEmpresa[] | null) {
  const porId = new Map((usuarios ?? []).map((u) => [u.id, u]));
  const ref = (id: string, rutRespaldo: string | null = null): UsuarioRef => {
    const u = porId.get(id);
    return { id, rut: u?.rut ?? rutRespaldo, nombre: u?.nombre ?? null };
  };
  const { usuarioRegistroId, usuarioLiberacionId, firmas, historial, ...resto } = detalle;
  return {
    ...resto,
    usuarioRegistro: ref(usuarioRegistroId),
    usuarioLiberacion: usuarioLiberacionId ? ref(usuarioLiberacionId) : null,
    firmas: firmas.map(({ usuarioId, ...f }) => ({ ...f, usuario: ref(usuarioId, f.rutFirmante) })),
    historial: historial.map(({ usuarioId, ...e }) => ({
      ...e,
      usuario: usuarioId ? ref(usuarioId) : null,
    })),
  };
}
