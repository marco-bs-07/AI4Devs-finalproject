import { cargarConfig } from '../src/config';

describe('cargarConfig', () => {
  it('aplica valores por defecto', () => {
    const config = cargarConfig({});
    expect(config.PORT).toBe(3000);
    expect(config.MS_USUARIOS_URL).toBe('http://ms-usuarios:8081');
  });

  it('falla con un mensaje claro si una variable es inválida', () => {
    expect(() => cargarConfig({ MS_BANCOS_URL: 'no-es-url' })).toThrow(/MS_BANCOS_URL/);
  });
});
