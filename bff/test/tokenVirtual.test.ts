import request from 'supertest';
import pino from 'pino';
import { Writable } from 'node:stream';
import { crearApp } from '../src/app';
import type {
  CodigoTotp,
  EmpresaDeUsuario,
  UsuarioAutenticado,
} from '../src/clients/usuariosClient';
import { problema, ProblemaHttp } from '../src/domain/problema';
import { crearGestorSesion } from '../src/seguridad/gestorSesion';
import {
  ANA,
  ELENA,
  LOS_ROBLES_ANA,
  PASSWORD,
  SECRETO_SESION,
  catalogosFalso,
  cookieSesion,
  crearAppDePrueba,
  operacionesFalso,
  relojManual,
  usuariosFalso,
} from './soporte';

const CARLA: UsuarioAutenticado = { id: 'a-3', rut: '15975346-8', nombre: 'Carla Apoderada' };
const LOS_ROBLES_CARLA: EmpresaDeUsuario = {
  ...LOS_ROBLES_ANA,
  tipo: 'APODERADO',
  funcionalidades: ['CONSULTAR', 'FIRMAR'],
};
const PACIFICO_ELENA: EmpresaDeUsuario = {
  empresaId: 'e-2',
  rut: '77654321-7',
  razonSocial: 'Comercial Pacífico Ltda.',
  tipo: 'DELEGADO',
  funcionalidades: ['CONSULTAR', 'REGISTRAR'],
};

const USUARIOS = { [ANA.rut]: ANA, [CARLA.rut]: CARLA, [ELENA.rut]: ELENA };
const EMPRESAS = {
  [ANA.id]: [LOS_ROBLES_ANA],
  [CARLA.id]: [LOS_ROBLES_CARLA],
  [ELENA.id]: [PACIFICO_ELENA, { ...LOS_ROBLES_CARLA }],
};

async function sesionDe(rut: string, opciones: { totp?: CodigoTotp | Error } = {}) {
  const manual = relojManual();
  const usuarios = usuariosFalso({ usuarios: USUARIOS, empresas: EMPRESAS, totp: opciones.totp });
  const app = crearAppDePrueba({ reloj: manual.reloj, usuarios: usuarios.client });
  const login = await request(app).post('/api/v1/auth/login').send({ rut, password: PASSWORD });
  const cookie = cookieSesion(login.headers['set-cookie'])!.split(';')[0]!;
  return { app, cookie, usuarios, manual };
}

describe('GET /api/v1/token-virtual (HU-10)', () => {
  it('Carla (apoderada) recibe su código, sin caché y con su contexto completo', async () => {
    const { app, cookie, usuarios } = await sesionDe(CARLA.rut);

    const res = await request(app).get('/api/v1/token-virtual').set('Cookie', cookie);

    expect(res.status).toBe(200);
    expect(res.body).toEqual({ codigo: '081804', segundosRestantes: 17 });
    expect(res.headers['cache-control']).toBe('no-store');
    expect(usuarios.llamadas.totpActual).toEqual([
      {
        usuarioId: CARLA.id,
        rut: CARLA.rut,
        empresaId: LOS_ROBLES_CARLA.empresaId,
        empresaRut: LOS_ROBLES_CARLA.rut,
        tipo: 'APODERADO',
        funcionalidades: ['CONSULTAR', 'FIRMAR'],
      },
    ]);
  });

  it('no renueva la sesión (decisión 3); las demás rutas sí', async () => {
    const { app, cookie } = await sesionDe(CARLA.rut);

    const token = await request(app).get('/api/v1/token-virtual').set('Cookie', cookie);
    const otra = await request(app).get('/api/v1/sesion').set('Cookie', cookie);

    expect(cookieSesion(token.headers['set-cookie'])).toBeUndefined();
    expect(cookieSesion(otra.headers['set-cookie'])).toBeDefined();
  });

  it('consultar el token cada 30 s no evita que la sesión caduque a los 15 min', async () => {
    const { app, cookie, manual } = await sesionDe(CARLA.rut);

    for (let i = 0; i < 29; i++) {
      manual.avanzar(30_000);
      await request(app).get('/api/v1/token-virtual').set('Cookie', cookie);
    }
    manual.avanzar(31_000);
    const res = await request(app).get('/api/v1/token-virtual').set('Cookie', cookie);

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('NO_AUTENTICADO');
  });

  it.each([
    ['Ana (delegada)', ANA.rut],
    ['Elena con Comercial Pacífico como empresa activa (decisión 4)', ELENA.rut],
  ])('%s → 403 SIN_FUNCIONALIDAD sin llamar a ms-usuarios', async (_n, rut) => {
    const { app, cookie, usuarios } = await sesionDe(rut);

    const res = await request(app).get('/api/v1/token-virtual').set('Cookie', cookie);

    expect(res.status).toBe(403);
    expect(res.body.codigo).toBe('SIN_FUNCIONALIDAD');
    expect(usuarios.llamadas.totpActual).toHaveLength(0);
  });

  it('sin sesión o con cookie manipulada → 401 NO_AUTENTICADO', async () => {
    const usuarios = usuariosFalso();
    const app = crearAppDePrueba({ usuarios: usuarios.client });

    const sin = await request(app).get('/api/v1/token-virtual');
    const mala = await request(app)
      .get('/api/v1/token-virtual')
      .set('Cookie', 'TAV_SESSION=manipulada');

    expect(sin.status).toBe(401);
    expect(sin.body.codigo).toBe('NO_AUTENTICADO');
    expect(mala.status).toBe(401);
    expect(usuarios.llamadas.totpActual).toHaveLength(0);
  });

  it.each([
    [
      '404 TOKEN_VIRTUAL_NO_DISPONIBLE',
      new ProblemaHttp(
        problema(404, 'TOKEN_VIRTUAL_NO_DISPONIBLE', 'Token virtual no disponible', 'x'),
      ),
      404,
    ],
    [
      '503 SERVICIO_NO_DISPONIBLE',
      new ProblemaHttp(problema(503, 'SERVICIO_NO_DISPONIBLE', 'Servicio no disponible')),
      503,
    ],
  ])('los errores del cliente se responden tal cual (%s)', async (codigo, error, status) => {
    const { app, cookie } = await sesionDe(CARLA.rut, { totp: error });

    const res = await request(app).get('/api/v1/token-virtual').set('Cookie', cookie);

    expect(res.status).toBe(status);
    expect(res.body.codigo).toBe(codigo.split(' ')[1]);
  });

  it('el código no aparece en los logs', async () => {
    let salida = '';
    const destino = new Writable({
      write(chunk, _e, cb) {
        salida += chunk.toString();
        cb();
      },
    });
    const { reloj } = relojManual();
    const usuarios = usuariosFalso({ usuarios: USUARIOS, empresas: EMPRESAS });
    const app = crearApp({
      servicios: {},
      verificarServicio: async () => 'UP',
      usuarios: usuarios.client,
      catalogos: catalogosFalso().client,
      operaciones: operacionesFalso().client,
      gestorSesion: crearGestorSesion(SECRETO_SESION, reloj, false),
      reloj,
      log: pino({ level: 'info' }, destino),
    });
    const login = await request(app)
      .post('/api/v1/auth/login')
      .send({ rut: CARLA.rut, password: PASSWORD });
    const cookie = cookieSesion(login.headers['set-cookie'])!.split(';')[0]!;

    const res = await request(app).get('/api/v1/token-virtual').set('Cookie', cookie);

    expect(res.body.codigo).toBe('081804');
    expect(salida).toContain('/api/v1/token-virtual');
    expect(salida).not.toContain('081804');
  });
});
