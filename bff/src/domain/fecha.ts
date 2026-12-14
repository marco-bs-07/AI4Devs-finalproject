import type { Reloj } from './reloj';

/** Zona de negocio (CLAUDE.md): "hoy" es siempre el día en Chile, no el del servidor ni el del navegador. */
export const ZONA_CHILE = 'America/Santiago';

const FORMATO_ISO = /^(\d{4})-(\d{2})-(\d{2})$/;

/** Fecha de hoy en Chile como 'YYYY-MM-DD'. */
export function hoyEnChile(reloj: Reloj): string {
  // formatToParts: no depende del formato de fecha de cada versión de ICU
  const partes = new Intl.DateTimeFormat('en-US', {
    timeZone: ZONA_CHILE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(reloj());
  const parte = (tipo: Intl.DateTimeFormatPartTypes) => partes.find((p) => p.type === tipo)!.value;
  return `${parte('year')}-${parte('month')}-${parte('day')}`;
}

/** true si es 'YYYY-MM-DD' y la fecha existe (rechaza 2026-02-30, 2026-9-18…). */
export function esFechaIso(texto: unknown): texto is string {
  if (typeof texto !== 'string') return false;
  const m = FORMATO_ISO.exec(texto);
  if (!m) return false;
  const [anio, mes, dia] = [Number(m[1]), Number(m[2]), Number(m[3])];
  const f = new Date(Date.UTC(anio, mes - 1, dia));
  return f.getUTCFullYear() === anio && f.getUTCMonth() === mes - 1 && f.getUTCDate() === dia;
}

/** Suma días calendario a una fecha ISO (aritmética en UTC: sin efectos del cambio de hora). */
export function sumarDias(fechaIso: string, dias: number): string {
  const [anio, mes, dia] = fechaIso.split('-').map(Number) as [number, number, number];
  return new Date(Date.UTC(anio, mes - 1, dia + dias)).toISOString().slice(0, 10);
}
