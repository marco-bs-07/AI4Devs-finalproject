import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import request from 'supertest';
import { crearUsuariosClient } from '../src/clients/usuariosClient';
import { correlationIdActual } from '../src/middlewares/correlationId';
import { crearFirmadorJwtInterno } from '../src/seguridad/jwtInterno';
import { PASSWORD, SECRETO_INTERNO, crearAppDePrueba, relojManual } from './soporte';

/**
 * El X-Correlation-Id que entra al BFF llega a ms-usuarios: app real + cliente real (cableado como en
 * server.ts) + un ms-usuarios falso, con un POST con body JSON (pasa por express.json).
 */
describe('correlation-id de punta a punta', () => {
  let srv: Server;
  afterEach(() => new Promise<void>((r) => srv.close(() => r())));

  it('el login propaga el X-Correlation-Id hasta ms-usuarios', async () => {
    let recibido: string | undefined;
    srv = createServer((req, res) => {
      recibido = req.headers['x-correlation-id'] as string;
      req.resume();
      req.on('end', () =>
        res.writeHead(401).end(JSON.stringify({ status: 401, codigo: 'CREDENCIALES_INVALIDAS' })),
      );
    });
    await new Promise<void>((r) => srv.listen(0, '127.0.0.1', () => r()));
    const url = `http://127.0.0.1:${(srv.address() as AddressInfo).port}`;
    const { reloj } = relojManual();
    const usuarios = crearUsuariosClient(
      url,
      crearFirmadorJwtInterno(SECRETO_INTERNO, reloj),
      1000,
      correlationIdActual,
    );

    const res = await request(crearAppDePrueba({ usuarios, reloj }))
      .post('/api/v1/auth/login')
      .set('X-Correlation-Id', 'e2e-correlacion-01')
      .send({ rut: '12.345.678-5', password: PASSWORD });

    expect(res.status).toBe(401);
    expect(recibido).toBe('e2e-correlacion-01');
  });
});
