import { esFechaIso, hoyEnChile, sumarDias } from '../src/domain/fecha';

describe('fecha', () => {
  it.each([
    ['2026-12-14T15:00:00Z', '2026-12-14'],
    ['2026-12-15T02:59:00Z', '2026-12-14'], // 23:59 en Chile (verano, UTC-3)
    ['2026-12-15T03:00:00Z', '2026-12-15'],
    ['2026-07-15T03:30:00Z', '2026-07-14'], // invierno (UTC-4): 23:30 del 14
  ])('hoyEnChile(%s) = %s', (instante, esperado) => {
    expect(hoyEnChile(() => new Date(instante))).toBe(esperado);
  });

  it('hoyEnChile no depende del formato de fecha de la configuración regional (formatToParts)', () => {
    expect(hoyEnChile(() => new Date('2027-01-01T03:00:00Z'))).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  });

  it.each(['2026-09-18', '2028-02-29'])('acepta %s', (f) => expect(esFechaIso(f)).toBe(true));

  it.each([
    '2026-02-29',
    '2026-02-30',
    '2026-9-18',
    '18-09-2026',
    '2026-09-18T00:00:00',
    '',
    20260918,
  ])('rechaza %p', (f) => expect(esFechaIso(f)).toBe(false));

  it('sumarDias cruza meses y años sin efecto del cambio de hora', () => {
    expect(sumarDias('2027-12-20', 15)).toBe('2028-01-04');
    expect(sumarDias('2026-09-01', 15)).toBe('2026-09-16');
  });
});
