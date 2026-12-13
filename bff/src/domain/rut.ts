/**
 * RUT chileno con módulo 11 (RN-01). Mismas reglas y vectores que el value object Rut de Java y el
 * validador del frontend: acepta puntos, ceros a la izquierda, espacios al inicio y al final, y DV en
 * minúscula. El guion es obligatorio. Forma normalizada: "12345678-5", con K mayúscula.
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

/** Devuelve el RUT normalizado, o null si no es válido. */
export function normalizarRut(texto: unknown): string | null {
  if (typeof texto !== 'string') return null;
  const limpio = texto.trim().replaceAll('.', '').toUpperCase();
  const m = FORMATO.exec(limpio);
  if (!m) return null;
  const numero = Number(m[1]);
  return digitoVerificador(numero) === m[2] ? `${numero}-${m[2]}` : null;
}

export const esRutValido = (texto: unknown): boolean => normalizarRut(texto) !== null;
