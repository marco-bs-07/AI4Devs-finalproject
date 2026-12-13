import type { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/**
 * RUT con módulo 11 (RN-01). Mismas reglas y vectores que el BFF (domain/rut.ts) y Java (Rut):
 * acepta puntos, ceros a la izquierda, espacios al inicio y al final, y DV en minúscula. El guion es obligatorio.
 */
const FORMATO = /^0*([1-9][0-9]{0,7})-([0-9K])$/;

export function digitoVerificador(numero: number): string {
  let suma = 0;
  let multiplicador = 2;
  for (let n = numero; n > 0; n = Math.floor(n / 10)) {
    suma += (n % 10) * multiplicador;
    multiplicador = multiplicador === 7 ? 2 : multiplicador + 1;
  }
  const resto = 11 - (suma % 11);
  return resto === 11 ? '0' : resto === 10 ? 'K' : String(resto);
}

export function normalizarRut(texto: string | null | undefined): string | null {
  if (typeof texto !== 'string') return null;
  const m = FORMATO.exec(texto.trim().replaceAll('.', '').toUpperCase());
  if (!m) return null;
  const numero = Number(m[1]);
  return digitoVerificador(numero) === m[2] ? `${numero}-${m[2]}` : null;
}

/** Validador de formulario: vacío lo resuelve `required`; inválido → { rut: true }. */
export const rutValidator: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const valor = control.value as string | null;
  if (!valor) return null;
  return normalizarRut(valor) ? null : { rut: true };
};
