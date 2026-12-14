import type { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';
import { aIso, esFinDeSemana } from '../fechas/fecha-iso';

export interface CalendarioHabil {
  /** Primera fecha elegible (yyyy-MM-dd): hoy, o mañana desde las 16:00 (decisión 1 de HU-03). */
  minima: string;
  /** Última fecha elegible (yyyy-MM-dd): hoy + 15. */
  maxima: string;
  feriados: ReadonlySet<string>;
}

/** true si la fecha se puede elegir: dentro del rango, no es fin de semana ni feriado (RN-04). */
export function esFechaHabil(fecha: Date, calendario: CalendarioHabil): boolean {
  const iso = aIso(fecha);
  return (
    iso >= calendario.minima &&
    iso <= calendario.maxima &&
    !esFinDeSemana(fecha) &&
    !calendario.feriados.has(iso)
  );
}

/**
 * Para fechas escritas a mano (el selector ya las filtra): no hábil o fuera de rango → { fechaHabil: true }.
 * Una fecha que no se pudo interpretar → { fechaInvalida: true }. Vacío lo resuelve `required`. El calendario
 * se lee en cada validación porque llega después de crear el formulario.
 */
export function fechaHabilValidator(calendario: () => CalendarioHabil | null): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const valor = control.value as Date | null;
    if (valor === null || valor === undefined) return null;
    if (!(valor instanceof Date) || Number.isNaN(valor.getTime())) return { fechaInvalida: true };
    const c = calendario();
    if (!c) return null;
    return esFechaHabil(valor, c) ? null : { fechaHabil: true };
  };
}
