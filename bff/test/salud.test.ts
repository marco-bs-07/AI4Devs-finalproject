import request from 'supertest';
import type { VerificarServicio } from '../src/clients/saludClient';
import { PASSWORD, cookieSesion, crearAppDePrueba } from './soporte';

const app = (verificar: VerificarServicio) => crearAppDePrueba({ verificar });

/** El detalle de salud requiere sesión (revisión de TEC-01, hallazgo 9). */
async function conSesion(a: ReturnType<typeof app>) {
  const res = await request(a)
    .post('/api/v1/auth/login')
    .send({ rut: '12345678-5', password: PASSWORD });
  return cookieSesion(res.headers['set-cookie'])!.split(';')[0]!;
}

describe('GET /api/v1/salud', () => {
  it('sin sesión responde 401 y no consulta a los servicios', async () => {
    const verificar = jest.fn<ReturnType<VerificarServicio>, Parameters<VerificarServicio>>();
    const res = await request(app(verificar)).get('/api/v1/salud');

    expect(res.status).toBe(401);
    expect(verificar).not.toHaveBeenCalled();
  });

  it('responde 200 UP con el detalle cuando todos los servicios están UP', async () => {
    const a = app(async () => 'UP');
    const res = await request(a)
      .get('/api/v1/salud')
      .set('Cookie', await conSesion(a));

    expect(res.status).toBe(200);
    expect(res.body).toEqual({
      estado: 'UP',
      servicios: { 'ms-usuarios': 'UP', 'ms-operaciones': 'UP' },
    });
  });

  it('responde 503 DEGRADADO si algún servicio está caído', async () => {
    const a = app(async (url) => (url === 'http://operaciones' ? 'DOWN' : 'UP'));
    const res = await request(a)
      .get('/api/v1/salud')
      .set('Cookie', await conSesion(a));

    expect(res.status).toBe(503);
    expect(res.body.estado).toBe('DEGRADADO');
    expect(res.body.servicios['ms-operaciones']).toBe('DOWN');
  });

  it('el liveness no consulta a los servicios', async () => {
    const verificar = jest.fn<ReturnType<VerificarServicio>, Parameters<VerificarServicio>>();
    const res = await request(app(verificar)).get('/api/v1/salud/vivo');

    expect(res.status).toBe(200);
    expect(verificar).not.toHaveBeenCalled();
  });
});

describe('transversales', () => {
  it('una ruta inexistente responde 404 en formato RFC 7807', async () => {
    const res = await request(app(async () => 'UP')).get('/api/v1/no-existe');

    expect(res.status).toBe(404);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.body).toMatchObject({ status: 404, codigo: 'RECURSO_NO_ENCONTRADO' });
  });

  it('propaga un X-Correlation-Id válido y genera uno si no viene', async () => {
    const conId = await request(app(async () => 'UP'))
      .get('/api/v1/salud/vivo')
      .set('X-Correlation-Id', 'abc12345-prueba');
    const sinId = await request(app(async () => 'UP')).get('/api/v1/salud/vivo');

    expect(conId.headers['x-correlation-id']).toBe('abc12345-prueba');
    expect(sinId.headers['x-correlation-id']).toMatch(/^[0-9a-f-]{36}$/);
  });

  it('no expone la cabecera x-powered-by', async () => {
    const res = await request(app(async () => 'UP')).get('/api/v1/salud/vivo');
    expect(res.headers['x-powered-by']).toBeUndefined();
  });
});

describe('detrás de nginx', () => {
  it('confía en un único salto de proxy (X-Forwarded-For de nginx)', () => {
    expect(app(async () => 'UP').get('trust proxy')).toBe(1);
  });
});
