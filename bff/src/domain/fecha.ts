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

/** Hora del corte (RN-05): desde las 16:00:00 de Chile la fecha de curse ya no puede ser hoy. */
export const HORA_CORTE = 16;

/** Hora (0-23) en Chile. */
export function horaEnChile(reloj: Reloj): number {
  const hora = new Intl.DateTimeFormat('en-US', {
    timeZone: ZONA_CHILE,
    hour: '2-digit',
    hourCycle: 'h23',
  })
    .formatToParts(reloj())
    .find((p) => p.type === 'hour')!.value;
  return Number(hora);
}

/**
 * Primera fecha de curse que se puede elegir al registrar (decisión 1 de HU-03): hoy antes de las 16:00 y
 * mañana desde las 16:00 (hora de Chile). El frontend salta después al próximo día hábil.
 */
export function fechaMinimaCurse(reloj: Reloj): string {
  const hoy = hoyEnChile(reloj);
  return horaEnChile(reloj) >= HORA_CORTE ? sumarDias(hoy, 1) : hoy;
}
