import { cargarConfig } from '../src/config';
import { SECRETO_INTERNO, SECRETO_SESION } from './soporte';

const base = { JWT_SESION_SECRET: SECRETO_SESION, JWT_INTERNO_SECRET: SECRETO_INTERNO };

describe('cargarConfig', () => {
  it('aplica valores por defecto', () => {
    const config = cargarConfig(base);
    expect(config.PORT).toBe(3000);
    expect(config.MS_USUARIOS_URL).toBe('http://ms-usuarios:8081');
    expect(config.COOKIE_SECURE).toBe(false);
  });

  it('falla con un mensaje claro si una variable es inválida', () => {
    expect(() => cargarConfig({ ...base, MS_BANCOS_URL: 'no-es-url' })).toThrow(/MS_BANCOS_URL/);
  });

  it('exige los secretos con al menos 32 bytes', () => {
    expect(() => cargarConfig({})).toThrow(/JWT_SESION_SECRET/);
    expect(() => cargarConfig({ ...base, JWT_INTERNO_SECRET: 'corto' })).toThrow(/32 bytes/);
  });

  it('exige que el secreto de sesión y el interno sean distintos', () => {
    expect(() => cargarConfig({ ...base, JWT_INTERNO_SECRET: SECRETO_SESION })).toThrow(
      /distintos/,
    );
  });

  it('COOKIE_SECURE=true activa la cookie Secure', () => {
    expect(cargarConfig({ ...base, COOKIE_SECURE: 'true' }).COOKIE_SECURE).toBe(true);
  });
});
