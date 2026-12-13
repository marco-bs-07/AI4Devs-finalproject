import { digitoVerificador, esRutValido, normalizarRut } from '../src/domain/rut';

/** RN-01. Mismos vectores que RutTest (Java) y rut.validator.spec.ts (frontend). */
describe('normalizarRut', () => {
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
  });

  it.each([
    '',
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
    expect(esRutValido(entrada)).toBe(false);
  });

  it('rechaza valores que no son texto', () => {
    expect(normalizarRut(12345678)).toBeNull();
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
