import { TestBed } from '@angular/core/testing';
import { MAT_DATE_LOCALE } from '@angular/material/core';
import { AdaptadorFechaChile } from './adaptador-fecha-chile';
import { aIso, desdeIso, esFinDeSemana } from './fecha-iso';

describe('fecha-iso (T9: sin desfase por zona horaria)', () => {
  const tzOriginal = process.env['TZ'];
  afterEach(() => (process.env['TZ'] = tzOriginal));

  it.each(['America/Santiago', 'Pacific/Auckland', 'America/Los_Angeles', 'UTC'])(
    'con TZ=%s el 15-12-2026 elegido en el selector se envía como 2026-12-15',
    (tz) => {
      process.env['TZ'] = tz;
      const elegida = new Date(2026, 11, 15); // lo que entrega el datepicker: medianoche local
      expect(aIso(elegida)).toBe('2026-12-15');
      expect(aIso(desdeIso('2026-12-15')!)).toBe('2026-12-15');
      expect(aIso(desdeIso('2027-01-01')!)).toBe('2027-01-01');
    },
  );

  it('desdeIso rechaza fechas inexistentes o mal formadas', () => {
    expect(desdeIso('2026-02-30')).toBeNull();
    expect(desdeIso('2026-12-15T00:00')).toBeNull();
    expect(desdeIso('15-12-2026')).toBeNull();
  });

  it('fin de semana', () => {
    expect(esFinDeSemana(new Date(2026, 11, 19))).toBe(true); // sábado
    expect(esFinDeSemana(new Date(2026, 11, 20))).toBe(true); // domingo
    expect(esFinDeSemana(new Date(2026, 11, 21))).toBe(false);
  });
});

describe('AdaptadorFechaChile', () => {
  let adaptador: AdaptadorFechaChile;
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [AdaptadorFechaChile, { provide: MAT_DATE_LOCALE, useValue: 'es-CL' }],
    });
    adaptador = TestBed.inject(AdaptadorFechaChile);
  });

  it('interpreta dd-mm-aaaa y dd/mm/aaaa como fecha local', () => {
    expect(aIso(adaptador.parse('15-12-2026')!)).toBe('2026-12-15');
    expect(aIso(adaptador.parse('5/1/2027')!)).toBe('2027-01-05');
  });

  it('una fecha imposible o un texto cualquiera es inválido; vacío es null', () => {
    expect(adaptador.isValid(adaptador.parse('30-02-2026')!)).toBe(false);
    expect(adaptador.isValid(adaptador.parse('mañana')!)).toBe(false);
    expect(adaptador.parse('')).toBeNull();
  });

  it('muestra la fecha como dd-mm-aaaa', () => {
    expect(adaptador.format(new Date(2026, 11, 5), { formato: 'dd-mm-aaaa' })).toBe('05-12-2026');
  });
});
