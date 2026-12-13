import jwt from 'jsonwebtoken';
import request from 'supertest';
import { crearFirmadorJwtInterno } from '../src/seguridad/jwtInterno';
import {
  PASSWORD,
  SECRETO_INTERNO,
  SECRETO_SESION,
  cookieSesion,
  crearAppDePrueba,
  relojManual,
} from './soporte';

const MIN = 60 * 1000;

async function iniciarSesion(app: ReturnType<typeof crearAppDePrueba>) {
  const res = await request(app)
    .post('/api/v1/auth/login')
    .send({ rut: '12345678-5', password: PASSWORD });
  return cookieSesion(res.headers['set-cookie'])!.split(';')[0]!;
}

const consultar = (app: ReturnType<typeof crearAppDePrueba>, cookie?: string) => {
  const r = request(app).get('/api/v1/sesion');
  return cookie ? r.set('Cookie', cookie) : r;
};

describe('GET /api/v1/sesion', () => {
  it('sin sesión → 401 NO_AUTENTICADO sin Set-Cookie', async () => {
    const res = await consultar(crearAppDePrueba());

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('NO_AUTENTICADO');
    expect(res.headers['set-cookie']).toBeUndefined();
  });

  it('con sesión devuelve los datos y renueva la cookie', async () => {
    const app = crearAppDePrueba();
    const cookie = await iniciarSesion(app);

    const res = await consultar(app, cookie);

    expect(res.status).toBe(200);
    expect(res.body.usuario.nombre).toBe('Ana Delegada');
    expect(res.body).not.toHaveProperty('inicioLogin');
    expect(cookieSesion(res.headers['set-cookie'])).toBeDefined();
  });

  it('ventana deslizante: actividad a los 14 y 28 min mantiene la sesión; 15 min de inactividad la cierra', async () => {
    const { reloj, avanzar } = relojManual();
    const app = crearAppDePrueba({ reloj });
    let cookie = await iniciarSesion(app);

    avanzar(14 * MIN);
    let res = await consultar(app, cookie);
    expect(res.status).toBe(200);
    cookie = cookieSesion(res.headers['set-cookie'])!.split(';')[0]!;

    avanzar(14 * MIN); // t+28: con la cookie original (exp t+15) ya no valdría
    res = await consultar(app, cookie);
    expect(res.status).toBe(200);
    cookie = cookieSesion(res.headers['set-cookie'])!.split(';')[0]!;

    avanzar(15 * MIN + 1000);
    res = await consultar(app, cookie);
    expect(res.status).toBe(401);
  });

  it('la cookie original expira a los 15 min aunque se use otra renovada', async () => {
    const { reloj, avanzar } = relojManual();
    const app = crearAppDePrueba({ reloj });
    const original = await iniciarSesion(app);

    avanzar(15 * MIN + 1000);
    expect((await consultar(app, original)).status).toBe(401);
  });

  it('tope absoluto de 8 h aunque haya actividad continua', async () => {
    const { reloj, avanzar } = relojManual();
    const app = crearAppDePrueba({ reloj });
    let cookie = await iniciarSesion(app);

    for (let t = 0; t < 8 * 60 - 14; t += 14) {
      avanzar(14 * MIN);
      const res = await consultar(app, cookie);
      expect(res.status).toBe(200);
      cookie = cookieSesion(res.headers['set-cookie'])!.split(';')[0]!;
    }
    avanzar(14 * MIN); // supera las 8 h desde el login
    expect((await consultar(app, cookie)).status).toBe(401);
  });

  it.each([
    ['firma alterada', (t: string) => t.slice(0, -2) + (t.endsWith('A') ? 'BB' : 'AA')],
    ['basura', () => 'no-es-un-jwt'],
  ])('cookie con %s → 401', async (_caso, alterar) => {
    const app = crearAppDePrueba();
    const cookie = await iniciarSesion(app);
    const token = cookie.split('=')[1]!;

    expect((await consultar(app, `TAV_SESSION=${alterar(token)}`)).status).toBe(401);
  });

  it('rechaza alg:none, otro secreto y un JWT interno usado como cookie', async () => {
    const app = crearAppDePrueba();
    const datos = {
      usuario: { id: 'a-1', rut: '12345678-5', nombre: 'X' },
      empresaActiva: {
        id: 'e',
        rut: '1-9',
        razonSocial: 'X',
        tipo: 'DELEGADO',
        funcionalidades: [],
      },
      empresas: [],
      inicioLogin: Math.floor(Date.parse('2026-12-14T15:00:00Z') / 1000),
      iss: 'tav-portal',
      aud: 'tav-portal',
      exp: Math.floor(Date.parse('2026-12-14T15:10:00Z') / 1000),
    };
    const sinFirma = jwt.sign(datos, '', { algorithm: 'none' });
    const otroSecreto = jwt.sign(datos, 'otro-secreto-de-al-menos-32-bytes-xx');
    const interno = crearFirmadorJwtInterno(SECRETO_INTERNO, relojManual().reloj).deUsuario({
      usuarioId: 'a-1',
      rut: '12345678-5',
    });
    const internoConSecretoDeSesion = crearFirmadorJwtInterno(
      SECRETO_SESION,
      relojManual().reloj,
    ).deUsuario({ usuarioId: 'a-1', rut: '12345678-5' });

    for (const token of [sinFirma, otroSecreto, interno, internoConSecretoDeSesion]) {
      expect((await consultar(app, `TAV_SESSION=${token}`)).status).toBe(401);
    }
  });
});
