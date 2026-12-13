import { FormControl } from '@angular/forms';
import { digitoVerificador, normalizarRut, rutValidator } from './rut.validator';

/** RN-01. Mismos vectores que bff/test/rut.test.ts y RutTest (Java). */
describe('rutValidator', () => {
  it.each([
    ['12.345.678-5', '12345678-5'],
    ['12345678-5', '12345678-5'],
    ['76.123.456-0', '76123456-0'],
    ['9.876.543-3', '9876543-3'],
    ['012.345.678-5', '12345678-5'],
    ['  12345678-5 ', '12345678-5'],
    ['10.000.013-K', '10000013-K'],
    ['10000013-k', '10000013-K'],
    ['10.000.004-0', '10000004-0'],
  ])('acepta %s → %s', (entrada, esperado) => {
    expect(normalizarRut(entrada)).toBe(esperado);
    expect(rutValidator(new FormControl(entrada))).toBeNull();
  });

  it.each([
    '12.345.678-9',
    '12345678',
    '12 345 678-5',
    'abc',
    '-5',
    '123456789-0',
    '0-0',
    '10000013-1',
    '76.123.456-K',
  ])('rechaza %p', (entrada) => {
    expect(normalizarRut(entrada)).toBeNull();
    expect(rutValidator(new FormControl(entrada))).toEqual({ rut: true });
  });

  it('deja el vacío a Validators.required', () => {
    expect(rutValidator(new FormControl(''))).toBeNull();
    expect(normalizarRut('')).toBeNull();
    expect(normalizarRut(null)).toBeNull();
  });

  it.each([
    [12345678, '5'],
    [10000013, 'K'],
    [10000004, '0'],
    [76123456, '0'],
    [11111111, '1'],
  ])('dígito verificador de %d es %s', (numero, dv) => {
    expect(digitoVerificador(numero)).toBe(dv);
  });
});
