import { FormControl } from '@angular/forms';
import { MONTO_MAXIMO, montoMinimoValidator } from './monto-minimo.validator';

describe('montoMinimoValidator (RN-03, T9)', () => {
  const validar = (valor: number | null) =>
    new FormControl<number | null>(valor, montoMinimoValidator).errors;

  it('acepta desde $1 y sin tope de negocio', () => {
    expect(validar(1)).toBeNull();
    expect(validar(5_000_000_000)).toBeNull();
    expect(validar(MONTO_MAXIMO)).toBeNull();
  });

  it('0, negativos y decimales → montoMinimo; sobre el máximo técnico → montoMaximo', () => {
    expect(validar(0)).toEqual({ montoMinimo: true });
    expect(validar(-5)).toEqual({ montoMinimo: true });
    expect(validar(1.5)).toEqual({ montoMinimo: true });
    expect(validar(MONTO_MAXIMO + 1)).toEqual({ montoMaximo: true });
  });

  it('vacío lo resuelve required', () => {
    expect(validar(null)).toBeNull();
  });
});
