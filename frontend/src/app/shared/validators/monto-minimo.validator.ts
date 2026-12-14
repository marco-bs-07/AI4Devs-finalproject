import type { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Máximo técnico (numeric(15,0)); RN-03 no fija un máximo de negocio. */
export const MONTO_MAXIMO = 999_999_999_999_999;

/** RN-03: entero ≥ 1 → si no, { montoMinimo: true }; sobre el máximo técnico → { montoMaximo: true }. */
export const montoMinimoValidator: ValidatorFn = (
  control: AbstractControl,
): ValidationErrors | null => {
  const valor = control.value as number | null;
  if (valor === null || valor === undefined) return null;
  if (!Number.isInteger(valor) || valor < 1) return { montoMinimo: true };
  return valor > MONTO_MAXIMO ? { montoMaximo: true } : null;
};
