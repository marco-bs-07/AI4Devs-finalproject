import cookieParser from 'cookie-parser';
import express from 'express';
import request from 'supertest';
import { autorizar, cargarSesion, requiereSesion } from '../src/middlewares/sesion';
import { manejadorErrores } from '../src/middlewares/errores';
import type { DatosSesion, Funcionalidad } from '../src/domain/sesion';
import { crearGestorSesion } from '../src/seguridad/gestorSesion';
import { SECRETO_SESION, relojManual } from './soporte';
import pino from 'pino';

/** RN-07 en el BFF: una ruta de prueba protegida con autorizar('FIRMAR'). */
function appConFirmar() {
  const { reloj } = relojManual();
  const gestor = crearGestorSesion(SECRETO_SESION, reloj, false);
  const app = express();
  app.use(cookieParser());
  app.use(cargarSesion(gestor));
  app.post('/emitir', express.json(), (req, res) => {
    gestor.emitir(res, req.body as DatosSesion);
    res.end();
  });
  app.get('/firmar', requiereSesion(gestor), autorizar('FIRMAR'), (_req, res) => {
    res.json({ ok: true });
  });
  app.use(manejadorErrores(pino({ level: 'silent' })));
  return { app, reloj };
}

async function cookieCon(
  app: express.Express,
  reloj: () => Date,
  funcionalidades: Funcionalidad[],
) {
  const datos: DatosSesion = {
    usuario: { id: 'u', rut: '12345678-5', nombre: 'X' },
    empresaActiva: {
      id: 'e',
      rut: '76123456-0',
      razonSocial: 'X',
      tipo: 'APODERADO',
      funcionalidades,
    },
    empresas: [],
    inicioLogin: Math.floor(reloj().getTime() / 1000),
  };
  const res = await request(app).post('/emitir').send(datos);
  return (res.headers['set-cookie'] as unknown as string[])[0]!.split(';')[0]!;
}

describe('autorizar(funcionalidad)', () => {
  it('sin la funcionalidad en la empresa activa → 403 SIN_FUNCIONALIDAD', async () => {
    const { app, reloj } = appConFirmar();
    const cookie = await cookieCon(app, reloj, ['REGISTRAR', 'LIBERAR', 'CONSULTAR', 'ANULAR']);

    const res = await request(app).get('/firmar').set('Cookie', cookie);

    expect(res.status).toBe(403);
    expect(res.body.codigo).toBe('SIN_FUNCIONALIDAD');
  });

  it('con la funcionalidad → pasa', async () => {
    const { app, reloj } = appConFirmar();
    const cookie = await cookieCon(app, reloj, ['FIRMAR']);

    expect((await request(app).get('/firmar').set('Cookie', cookie)).status).toBe(200);
  });

  it('sin sesión → 401 antes de evaluar la funcionalidad', async () => {
    const { app } = appConFirmar();
    expect((await request(app).get('/firmar')).status).toBe(401);
  });
});
