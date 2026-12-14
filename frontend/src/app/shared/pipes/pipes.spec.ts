import { CuentaPipe, enmascararCuenta } from './cuenta.pipe';
import { RutPipe, formatearRut } from './rut.pipe';

describe('RutPipe (T9)', () => {
  it('muestra el RUT con puntos y K mayúscula', () => {
    expect(formatearRut('76543210-3')).toBe('76.543.210-3');
    expect(formatearRut('1234567-4')).toBe('1.234.567-4');
    expect(formatearRut('10000013-k')).toBe('10.000.013-K');
    expect(new RutPipe().transform('76.543.210-3')).toBe('76.543.210-3');
  });

  it('un RUT inválido se devuelve tal cual', () => {
    expect(formatearRut('76543210-9')).toBe('76543210-9');
    expect(formatearRut(null)).toBe('');
  });
});

describe('CuentaPipe', () => {
  it('enmascara dejando los 4 últimos dígitos', () => {
    expect(enmascararCuenta('0011223344')).toBe('****3344');
    expect(new CuentaPipe().transform('0022334455')).toBe('****4455');
    expect(enmascararCuenta('123')).toBe('123');
  });
});
