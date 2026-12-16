import { InjectionToken } from '@angular/core';

/** Reloj inyectable (CLAUDE.md: la hora nunca se lee directo en la lógica); los tests lo fijan. */
export const RELOJ = new InjectionToken<() => Date>('RELOJ', {
  providedIn: 'root',
  factory: () => () => new Date(),
});

/** Fecha de hoy en Chile (America/Santiago) como "yyyy-MM-dd", sin importar la zona del navegador. */
export function hoyEnChile(ahora: Date): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Santiago',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(ahora);
}
