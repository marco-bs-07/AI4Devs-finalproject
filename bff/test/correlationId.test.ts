import express from 'express';
import request from 'supertest';
import { correlationId, correlationIdActual } from '../src/middlewares/correlationId';

/** El id de la petición queda disponible (AsyncLocalStorage) también después de un await. */
describe('correlationId', () => {
  const app = express();
  app.use(correlationId);
  app.get('/eco', async (_req, res) => {
    await new Promise((r) => setTimeout(r, 5));
    res.json({ id: correlationIdActual() });
  });

  it('reutiliza el id entrante válido y lo expone a los clientes', async () => {
    const res = await request(app).get('/eco').set('X-Correlation-Id', 'abc12345');
    expect(res.headers['x-correlation-id']).toBe('abc12345');
    expect(res.body.id).toBe('abc12345');
  });

  it('genera uno si el entrante no es válido', async () => {
    const res = await request(app).get('/eco').set('X-Correlation-Id', 'x;rm');
    expect(res.body.id).toMatch(/^[0-9a-f-]{36}$/);
    expect(res.headers['x-correlation-id']).toBe(res.body.id);
  });

  it('fuera de una petición no hay id', () => {
    expect(correlationIdActual()).toBeUndefined();
  });
});
