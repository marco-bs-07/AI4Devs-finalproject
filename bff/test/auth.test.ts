import request from 'supertest';
import {
  ANA,
  ELENA,
  LOS_ROBLES_ANA,
  PASSWORD,
  cookieSesion,
  crearAppDePrueba,
  usuariosFalso,
} from './soporte';
import { problema, ProblemaHttp } from '../src/domain/problema';

const login = (app: ReturnType<typeof crearAppDePrueba>, cuerpo: unknown) =>
  request(app)
    .post('/api/v1/auth/login')
    .send(cuerpo as object);

describe('POST /api/v1/auth/login', () => {
  it('login exitoso: cookie de sesión segura y cuerpo con usuario, empresa activa y menú', async () => {
    const res = await login(crearAppDePrueba(), { rut: '12.345.678-5', password: PASSWORD });

    expect(res.status).toBe(200);
    expect(res.body).toEqual({
      usuario: ANA,
      empresaActiva: {
        id: 'e-1',
        rut: '76123456-0',
        razonSocial: 'Inversiones Los Robles SpA',
        tipo: 'DELEGADO',
        funcionalidades: ['ANULAR', 'CONSULTAR', 'LIBERAR', 'REGISTRAR'],
      },
      empresas: [{ id: 'e-1', rut: '76123456-0', razonSocial: 'Inversiones Los Robles SpA' }],
    });
    const cookie = cookieSesion(res.headers['set-cookie']);
    expect(cookie).toBeDefined();
    expect(cookie).toMatch(/; HttpOnly/);
    expect(cookie).toMatch(/; SameSite=Strict/);
    expect(cookie).toMatch(/; Path=\//);
    expect(cookie).not.toMatch(/; Secure/);
    expect(cookie).not.toMatch(/Domain=/i);
    expect(JSON.stringify(res.body)).not.toContain(cookie!.split(';')[0]!.split('=')[1]);
  });

  it('marca la cookie Secure cuando COOKIE_SECURE=true', async () => {
    const res = await login(crearAppDePrueba({ cookieSecure: true }), {
      rut: '12345678-5',
      password: PASSWORD,
    });
    expect(cookieSesion(res.headers['set-cookie'])).toMatch(/; Secure/);
  });

  it('normaliza el RUT (puntos, k minúscula) antes de llamar a ms-usuarios', async () => {
    const falso = usuariosFalso();
    const app = crearAppDePrueba({ usuarios: falso.client });

    await login(app, { rut: '12.345.678-5', password: PASSWORD });
    await login(app, { rut: '10.000.013-k', password: 'x' });

    expect(falso.llamadas.autenticar.map((l) => l.rut)).toEqual(['12345678-5', '10000013-K']);
  });

  it('elige como empresa activa la primera que entrega ms-usuarios (HU-02 mínima)', async () => {
    const pacifico = {
      ...LOS_ROBLES_ANA,
      empresaId: 'e-2',
      razonSocial: 'Comercial Pacífico Ltda.',
    };
    const robles = {
      ...LOS_ROBLES_ANA,
      tipo: 'APODERADO' as const,
      funcionalidades: ['FIRMAR' as const],
    };
    const falso = usuariosFalso({
      usuarios: { [ELENA.rut]: ELENA },
      empresas: { [ELENA.id]: [pacifico, robles] },
    });

    const res = await login(crearAppDePrueba({ usuarios: falso.client }), {
      rut: '18.765.432-7',
      password: PASSWORD,
    });

    expect(res.body.empresaActiva.razonSocial).toBe('Comercial Pacífico Ltda.');
    expect(res.body.empresas).toHaveLength(2);
  });

  it.each([
    ['contraseña errónea', { rut: '12345678-5', password: 'otra' }],
    ['RUT inexistente', { rut: '11.111.111-1', password: PASSWORD }],
  ])('%s → 401 genérico sin cookie', async (_caso, cuerpo) => {
    const res = await login(crearAppDePrueba(), cuerpo);

    expect(res.status).toBe(401);
    expect(res.body).toMatchObject({
      codigo: 'CREDENCIALES_INVALIDAS',
      detail: 'RUT o contraseña incorrectos',
    });
    expect(cookieSesion(res.headers['set-cookie'])).toBeUndefined();
  });

  it('SIN_EMPRESAS solo con la contraseña correcta; con la errónea, 401 genérico', async () => {
    const falso = usuariosFalso({ empresas: {} });
    const app = crearAppDePrueba({ usuarios: falso.client });

    const correcta = await login(app, { rut: '12345678-5', password: PASSWORD });
    const erronea = await login(app, { rut: '12345678-5', password: 'otra' });

    expect(correcta.status).toBe(403);
    expect(correcta.body).toMatchObject({
      codigo: 'SIN_EMPRESAS',
      detail: 'Su usuario no tiene empresas habilitadas',
    });
    expect(cookieSesion(correcta.headers['set-cookie'])).toBeUndefined();
    expect(erronea.status).toBe(401);
  });

  it('503 sin cookie si ms-usuarios falla al obtener las empresas', async () => {
    const fallo = new ProblemaHttp(
      problema(503, 'SERVICIO_NO_DISPONIBLE', 'Servicio no disponible'),
    );
    const res = await login(crearAppDePrueba({ usuarios: usuariosFalso({ fallo }).client }), {
      rut: '12345678-5',
      password: PASSWORD,
    });

    expect(res.status).toBe(503);
    expect(res.body.codigo).toBe('SERVICIO_NO_DISPONIBLE');
    expect(cookieSesion(res.headers['set-cookie'])).toBeUndefined();
  });

  it.each([
    ['RUT inválido', { rut: '12.345.678-9', password: PASSWORD }, 'rut'],
    ['RUT numérico', { rut: 12345678, password: PASSWORD }, 'rut'],
    ['password vacía', { rut: '12345678-5', password: '' }, 'password'],
    ['password de más de 72 bytes', { rut: '12345678-5', password: 'ñ'.repeat(37) }, 'password'],
    ['sin cuerpo', {}, 'rut'],
  ])('%s → 400 SOLICITUD_INVALIDA', async (_caso, cuerpo, campo) => {
    const falso = usuariosFalso();
    const res = await login(crearAppDePrueba({ usuarios: falso.client }), cuerpo);

    expect(res.status).toBe(400);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.body.codigo).toBe('SOLICITUD_INVALIDA');
    expect(res.body.errores.map((e: { campo: string }) => e.campo)).toContain(campo);
    expect(falso.llamadas.autenticar).toHaveLength(0);
  });

  it.each([
    ['sin cuerpo', {}, 'rut', 'OBLIGATORIO'],
    ['password vacía', { rut: '12345678-5', password: '' }, 'password', 'OBLIGATORIO'],
    ['RUT vacío o en blanco', { rut: '  ', password: PASSWORD }, 'rut', 'OBLIGATORIO'],
    ['RUT numérico', { rut: 12345678, password: PASSWORD }, 'rut', 'VALOR_INVALIDO'],
    ['RUT con DV erróneo', { rut: '12.345.678-9', password: PASSWORD }, 'rut', 'RUT_INVALIDO'],
  ])('%s → errores[] con el código del catálogo', async (_caso, cuerpo, campo, codigo) => {
    const res = await login(crearAppDePrueba(), cuerpo);

    expect(res.body.errores).toContainEqual({ campo, codigo });
  });

  it('JSON mal formado → 400 problem+json (nunca HTML)', async () => {
    const res = await request(crearAppDePrueba())
      .post('/api/v1/auth/login')
      .set('Content-Type', 'application/json')
      .send('{no es json');

    expect(res.status).toBe(400);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.body.codigo).toBe('SOLICITUD_INVALIDA');
    expect(res.body.errores).toEqual([{ campo: 'body', codigo: 'VALOR_INVALIDO' }]);
  });

  it('nunca registra la contraseña en la respuesta', async () => {
    const res = await login(crearAppDePrueba(), { rut: '12345678-5', password: PASSWORD });
    expect(JSON.stringify(res.body)).not.toContain(PASSWORD);
  });
});

describe('POST /api/v1/auth/logout', () => {
  it('borra la cookie con un único Set-Cookie expirado y sin reemitirla', async () => {
    const app = crearAppDePrueba();
    const entrada = await login(app, { rut: '12345678-5', password: PASSWORD });
    const cookie = cookieSesion(entrada.headers['set-cookie'])!.split(';')[0]!;

    const res = await request(app).post('/api/v1/auth/logout').set('Cookie', cookie);

    expect(res.status).toBe(204);
    const setCookie = res.headers['set-cookie'] as unknown as string[];
    expect(setCookie.filter((c) => c.startsWith('TAV_SESSION='))).toHaveLength(1);
    expect(setCookie[0]).toMatch(/^TAV_SESSION=;/);
    expect(setCookie[0]).toMatch(/Expires=Thu, 01 Jan 1970/);
    expect(setCookie[0]).toMatch(/; HttpOnly/);
    expect(setCookie[0]).toMatch(/; SameSite=Strict/);
  });

  it('es idempotente: sin sesión también responde 204', async () => {
    const res = await request(crearAppDePrueba()).post('/api/v1/auth/logout');
    expect(res.status).toBe(204);
  });
});
