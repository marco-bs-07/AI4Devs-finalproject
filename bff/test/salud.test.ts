import request from 'supertest';
import { crearApp } from '../src/app';
import type { VerificarServicio } from '../src/clients/saludClient';

const servicios = {
  'ms-usuarios': 'http://usuarios',
  'ms-operaciones': 'http://operaciones',
};

const app = (verificar: VerificarServicio) => crearApp({ servicios, verificarServicio: verificar });

describe('GET /api/v1/salud', () => {
  it('responde 200 UP con el detalle cuando todos los servicios están UP', async () => {
    const res = await request(app(async () => 'UP')).get('/api/v1/salud');

    expect(res.status).toBe(200);
    expect(res.body).toEqual({
      estado: 'UP',
      servicios: { 'ms-usuarios': 'UP', 'ms-operaciones': 'UP' },
    });
  });

  it('responde 503 DEGRADADO si algún servicio está caído', async () => {
    const res = await request(
      app(async (url) => (url === 'http://operaciones' ? 'DOWN' : 'UP')),
    ).get('/api/v1/salud');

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
    const a = crearApp({ servicios, verificarServicio: async () => 'UP' });
    expect(a.get('trust proxy')).toBe(1);
  });
});
