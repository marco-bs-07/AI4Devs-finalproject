import { hoyEnChile } from './hoy-chile';

describe('hoyEnChile', () => {
  it('usa la fecha de Chile, no la UTC', () => {
    // 02:30 UTC del 16 = 23:30 del 15 en Chile (verano, UTC-3)
    expect(hoyEnChile(new Date('2026-12-16T02:30:00Z'))).toBe('2026-12-15');
    expect(hoyEnChile(new Date('2026-12-16T03:00:00Z'))).toBe('2026-12-16');
    // Invierno (UTC-4)
    expect(hoyEnChile(new Date('2026-07-16T03:30:00Z'))).toBe('2026-07-15');
  });
});
