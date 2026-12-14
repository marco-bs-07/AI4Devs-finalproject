/**
 * Fechas de negocio como 'yyyy-MM-dd' sin zona horaria. El datepicker trabaja con Date a medianoche local:
 * se convierte con los componentes locales (nunca con toISOString, que pasa a UTC y puede cambiar el día).
 */
const ISO = /^(\d{4})-(\d{2})-(\d{2})$/;

export function aIso(fecha: Date): string {
  const mm = String(fecha.getMonth() + 1).padStart(2, '0');
  const dd = String(fecha.getDate()).padStart(2, '0');
  return `${fecha.getFullYear()}-${mm}-${dd}`;
}

export function desdeIso(iso: string): Date | null {
  const m = ISO.exec(iso);
  if (!m) return null;
  const [anio, mes, dia] = [Number(m[1]), Number(m[2]), Number(m[3])];
  const fecha = new Date(anio, mes - 1, dia);
  return fecha.getFullYear() === anio && fecha.getMonth() === mes - 1 && fecha.getDate() === dia
    ? fecha
    : null;
}

export const esFinDeSemana = (fecha: Date): boolean => fecha.getDay() === 0 || fecha.getDay() === 6;
