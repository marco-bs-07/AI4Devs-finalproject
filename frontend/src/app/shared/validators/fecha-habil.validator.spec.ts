import { FormControl } from '@angular/forms';
import { type CalendarioHabil, esFechaHabil, fechaHabilValidator } from './fecha-habil.validator';

const CALENDARIO: CalendarioHabil = {
  minima: '2026-12-14',
  maxima: '2026-12-29',
  feriados: new Set(['2026-12-25']),
};

describe('fechaHabilValidator (RN-04, T9)', () => {
  const validar = (fecha: Date | null, calendario: CalendarioHabil | null = CALENDARIO) =>
    new FormControl<Date | null>(
      fecha,
      fechaHabilValidator(() => calendario),
    ).errors;

  it('acepta un día hábil dentro del rango, incluidos los bordes', () => {
    expect(validar(new Date(2026, 11, 14))).toBeNull();
    expect(validar(new Date(2026, 11, 29))).toBeNull();
  });

  it.each([
    ['sábado', new Date(2026, 11, 19)],
    ['domingo', new Date(2026, 11, 20)],
    ['feriado (Navidad)', new Date(2026, 11, 25)],
    ['antes del mínimo', new Date(2026, 11, 11)],
    ['después de hoy + 15', new Date(2026, 11, 30)],
  ])('%s → fechaHabil', (_caso, fecha) => {
    expect(validar(fecha)).toEqual({ fechaHabil: true });
  });

  it('desde las 16:00 el mínimo es mañana: hoy deja de ser elegible', () => {
    const tarde = { ...CALENDARIO, minima: '2026-12-15' };
    expect(esFechaHabil(new Date(2026, 11, 14), tarde)).toBe(false);
    expect(esFechaHabil(new Date(2026, 11, 15), tarde)).toBe(true);
  });

  it('vacío lo resuelve required; fecha inválida → fechaInvalida; sin calendario no valida aún', () => {
    expect(validar(null)).toBeNull();
    expect(validar(new Date(Number.NaN))).toEqual({ fechaInvalida: true });
    expect(validar(new Date(2026, 11, 19), null)).toBeNull();
  });
});
