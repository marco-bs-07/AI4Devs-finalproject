import request from 'supertest';
import { problema, ProblemaHttp } from '../src/domain/problema';
import {
  ANA,
  ELENA,
  LOS_ROBLES_ANA,
  PASSWORD,
  catalogosFalso,
  cookieSesion,
  crearAppDePrueba,
  relojManual,
  usuariosFalso,
} from './soporte';

type App = ReturnType<typeof crearAppDePrueba>;

async function iniciarSesion(app: App): Promise<string> {
  const res = await request(app)
    .post('/api/v1/auth/login')
    .send({ rut: '12.345.678-5', password: PASSWORD });
  return cookieSesion(res.headers['set-cookie'])!.split(';')[0]!;
}

/** App con reloj, catálogos falsos y una sesión de Ana ya iniciada. */
async function conSesion(
  opciones: { inicio?: Date; funcionalidades?: string[]; fallo?: Error } = {},
) {
  const manual = relojManual(opciones.inicio);
  const catalogos = catalogosFalso({ fallo: opciones.fallo });
  const usuarios = usuariosFalso({
    empresas: {
      [ANA.id]: [
        {
          ...LOS_ROBLES_ANA,
          funcionalidades: (opciones.funcionalidades ??
            LOS_ROBLES_ANA.funcionalidades) as typeof LOS_ROBLES_ANA.funcionalidades,
        },
      ],
    },
  });
  const app = crearAppDePrueba({
    reloj: manual.reloj,
    catalogos: catalogos.client,
    usuarios: usuarios.client,
  });
  const cookie = await iniciarSesion(app);
  return { app, cookie, catalogos, manual };
}

const RUTAS = [
  '/api/v1/catalogos/feriados',
  '/api/v1/catalogos/bancos?servicio=LBTR',
  '/api/v1/catalogos/cuentas',
];

describe('catálogos sin sesión (T14)', () => {
  it.each(RUTAS)('%s sin cookie → 401 sin llamar al servicio', async (ruta) => {
    const catalogos = catalogosFalso();
    const res = await request(crearAppDePrueba({ catalogos: catalogos.client })).get(ruta);

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('NO_AUTENTICADO');
    expect(catalogos.llamadas.feriados).toHaveLength(0);
    expect(catalogos.llamadas.bancos).toHaveLength(0);
    expect(catalogos.llamadas.cuentas).toHaveLength(0);
  });

  it.each(RUTAS)('%s con cookie manipulada o expirada → 401', async (ruta) => {
    const { app, cookie, catalogos, manual } = await conSesion();
    const manipulada = cookie.slice(0, -3) + 'abc';

    expect((await request(app).get(ruta).set('Cookie', manipulada)).status).toBe(401);
    manual.avanzar(16 * 60 * 1000);
    expect((await request(app).get(ruta).set('Cookie', cookie)).status).toBe(401);
    expect(
      catalogos.llamadas.feriados.length +
        catalogos.llamadas.bancos.length +
        catalogos.llamadas.cuentas.length,
    ).toBe(0);
  });
});

describe('GET /api/v1/catalogos/feriados', () => {
  it('sin parámetros usa hoy..hoy+15 en Chile y responde la forma reducida (T15, T16)', async () => {
    const { app, cookie, catalogos } = await conSesion({
      inicio: new Date('2026-12-14T15:00:00Z'),
    });

    const res = await request(app).get('/api/v1/catalogos/feriados').set('Cookie', cookie);

    expect(res.status).toBe(200);
    expect(res.headers['cache-control']).toBe('private, no-cache');
    expect(res.body).toEqual({
      hoy: '2026-12-14',
      fechaMinimaCurse: '2026-12-14',
      desde: '2026-12-14',
      hasta: '2026-12-29',
      feriados: [
        { fecha: '2026-12-25', descripcion: 'Navidad' },
        { fecha: '2026-12-31', descripcion: 'Feriado bancario de fin de año' },
      ],
    });
    expect(catalogos.llamadas.feriados[0]).toMatchObject({
      desde: '2026-12-14',
      hasta: '2026-12-29',
    });
  });

  it('a las 22:30 de Chile (ya es mañana en UTC) "hoy" sigue siendo el día chileno (T16)', async () => {
    const { app, cookie } = await conSesion({ inicio: new Date('2026-12-15T01:30:00Z') });

    const res = await request(app).get('/api/v1/catalogos/feriados').set('Cookie', cookie);

    expect(res.body.hoy).toBe('2026-12-14');
    expect(res.body.hasta).toBe('2026-12-29');
  });

  describe('fechaMinimaCurse: corte de las 16:00 de Chile (decisión 1 de HU-03, T8b)', () => {
    it.each([
      ['15:59:59 (verano, UTC-3) → hoy', '2026-12-14T18:59:59Z', '2026-12-14'],
      ['16:00:00 → mañana', '2026-12-14T19:00:00Z', '2026-12-15'],
      ['23:30 (ya es mañana en UTC) → mañana chileno', '2026-12-15T02:30:00Z', '2026-12-15'],
      ['31-12 a las 16:00 → cruza el año', '2026-12-31T19:00:00Z', '2027-01-01'],
      ['invierno (UTC-4): 15:59 → hoy', '2026-07-15T19:59:00Z', '2026-07-15'],
      ['invierno (UTC-4): 16:00 → mañana', '2026-07-15T20:00:00Z', '2026-07-16'],
    ])('%s', async (_caso, instante, esperada) => {
      const { app, cookie } = await conSesion({ inicio: new Date(instante) });

      const res = await request(app).get('/api/v1/catalogos/feriados').set('Cookie', cookie);

      expect(res.status).toBe(200);
      expect(res.body.fechaMinimaCurse).toBe(esperada);
    });
  });

  it('el rango que cruza el año suma días calendario', async () => {
    const { app, cookie } = await conSesion({ inicio: new Date('2027-12-20T15:00:00Z') });

    const res = await request(app).get('/api/v1/catalogos/feriados').set('Cookie', cookie);

    expect(res.body).toMatchObject({ hoy: '2027-12-20', hasta: '2028-01-04' });
  });

  it('con desde y hasta los pasa tal cual y envía el contexto de la sesión', async () => {
    const { app, cookie, catalogos } = await conSesion();

    const conRango = await request(app)
      .get('/api/v1/catalogos/feriados?desde=2026-09-01&hasta=2026-09-30')
      .set('Cookie', cookie);

    expect(conRango.headers['cache-control']).toBe('private, max-age=300');
    expect(catalogos.llamadas.feriados[0]).toEqual({
      contexto: {
        usuarioId: ANA.id,
        rut: ANA.rut,
        empresaId: LOS_ROBLES_ANA.empresaId,
        empresaRut: LOS_ROBLES_ANA.rut,
        tipo: 'DELEGADO',
        funcionalidades: LOS_ROBLES_ANA.funcionalidades,
      },
      desde: '2026-09-01',
      hasta: '2026-09-30',
    });
  });

  it.each([
    ['desde=2026-02-30&hasta=2026-03-01', 'desde', 'VALOR_INVALIDO'],
    ['desde=2026-9-18&hasta=2026-09-30', 'desde', 'VALOR_INVALIDO'],
    ['desde=2026-09-01&hasta=18-09-2026', 'hasta', 'VALOR_INVALIDO'],
    ['desde=2026-09-01&desde=2026-09-02&hasta=2026-09-30', 'desde', 'VALOR_INVALIDO'],
    ['desde=&hasta=2026-09-30', 'desde', 'OBLIGATORIO'],
    ['desde=2026-09-01', 'hasta', 'OBLIGATORIO'],
    ['hasta=2026-09-30', 'desde', 'OBLIGATORIO'],
  ])('%s → 400 %s/%s sin llamar a ms-feriados (T17)', async (query, campo, codigo) => {
    const { app, cookie, catalogos } = await conSesion();

    const res = await request(app).get(`/api/v1/catalogos/feriados?${query}`).set('Cookie', cookie);

    expect(res.status).toBe(400);
    expect(res.body.errores).toContainEqual({ campo, codigo });
    expect(catalogos.llamadas.feriados).toHaveLength(0);
  });

  it('reenvía el 422 de ms-feriados', async () => {
    const fallo = new ProblemaHttp(
      problema(422, 'CALENDARIO_NO_DISPONIBLE', 'Calendario no disponible'),
    );
    const { app, cookie } = await conSesion({ fallo });

    const res = await request(app).get('/api/v1/catalogos/feriados').set('Cookie', cookie);

    expect(res.status).toBe(422);
    expect(res.body.codigo).toBe('CALENDARIO_NO_DISPONIBLE');
  });
});

describe('GET /api/v1/catalogos/bancos', () => {
  it('responde solo código y nombre (T15)', async () => {
    const { app, cookie, catalogos } = await conSesion();

    const res = await request(app)
      .get('/api/v1/catalogos/bancos?servicio=LBTR')
      .set('Cookie', cookie);

    expect(res.status).toBe(200);
    expect(res.body).toEqual([{ codigo: '101', nombre: 'Banco Austral' }]);
    expect(res.headers['cache-control']).toBe('private, max-age=300');
    expect(catalogos.llamadas.bancos[0]!.servicio).toBe('LBTR');
  });

  it.each([
    ['', 'OBLIGATORIO'],
    ['?servicio=', 'OBLIGATORIO'],
    ['?servicio=lbtr', 'VALOR_INVALIDO'],
    ['?servicio=XYZ', 'VALOR_INVALIDO'],
    ['?servicio=LBTR&servicio=TEF', 'VALOR_INVALIDO'],
  ])('servicio "%s" → 400 %s sin llamar a ms-bancos (T17)', async (query, codigo) => {
    const { app, cookie, catalogos } = await conSesion();

    const res = await request(app).get(`/api/v1/catalogos/bancos${query}`).set('Cookie', cookie);

    expect(res.status).toBe(400);
    expect(res.body.errores).toEqual([{ campo: 'servicio', codigo }]);
    expect(catalogos.llamadas.bancos).toHaveLength(0);
  });

  it('503 si ms-bancos no responde', async () => {
    const fallo = new ProblemaHttp(
      problema(503, 'SERVICIO_NO_DISPONIBLE', 'Servicio no disponible'),
    );
    const { app, cookie } = await conSesion({ fallo });

    const res = await request(app)
      .get('/api/v1/catalogos/bancos?servicio=TEF')
      .set('Cookie', cookie);

    expect(res.status).toBe(503);
  });
});

describe('sin funcionalidad requerida (T19)', () => {
  it.each(RUTAS)('%s responde 200 con una sesión que solo tiene CONSULTAR', async (ruta) => {
    const { app, cookie } = await conSesion({ funcionalidades: ['CONSULTAR'] });

    expect((await request(app).get(ruta).set('Cookie', cookie)).status).toBe(200);
  });
});

describe('GET /api/v1/catalogos/cuentas (T14 de HU-12a)', () => {
  const PACIFICO = {
    empresaId: 'e-2',
    rut: '77654321-7',
    razonSocial: 'Comercial Pacífico Ltda.',
    tipo: 'DELEGADO' as const,
    funcionalidades: ['CONSULTAR', 'REGISTRAR'] as typeof LOS_ROBLES_ANA.funcionalidades,
  };
  const ROBLES_ELENA = {
    ...LOS_ROBLES_ANA,
    tipo: 'APODERADO' as const,
    funcionalidades: ['FIRMAR'] as typeof LOS_ROBLES_ANA.funcionalidades,
  };

  async function sesionDeElena(empresas: (typeof LOS_ROBLES_ANA)[]) {
    const catalogos = catalogosFalso();
    const app = crearAppDePrueba({
      catalogos: catalogos.client,
      usuarios: usuariosFalso({
        usuarios: { [ELENA.rut]: ELENA },
        empresas: { [ELENA.id]: empresas },
      }).client,
    });
    const login = await request(app)
      .post('/api/v1/auth/login')
      .send({ rut: '18.765.432-7', password: PASSWORD });
    return { app, catalogos, cookie: cookieSesion(login.headers['set-cookie'])!.split(';')[0]! };
  }

  it('Ana recibe las 4 cuentas de Los Robles, solo número y moneda, sin caché', async () => {
    const { app, cookie, catalogos } = await conSesion();

    const res = await request(app).get('/api/v1/catalogos/cuentas').set('Cookie', cookie);

    expect(res.status).toBe(200);
    expect(res.headers['cache-control']).toBe('private, no-cache');
    expect(res.body).toEqual([
      { numero: '0011223344', moneda: 'CLP' },
      { numero: '0011223345', moneda: 'CLP' },
      { numero: '0011223346', moneda: 'CLP' },
      { numero: '0011223347', moneda: 'CLP' },
    ]);
    expect(catalogos.llamadas.cuentas).toEqual([
      {
        contexto: expect.objectContaining({
          usuarioId: ANA.id,
          empresaId: LOS_ROBLES_ANA.empresaId,
        }),
        rutTitular: '76123456-0',
      },
    ]);
  });

  it('el RUT sale de la sesión: los parámetros de la query se ignoran', async () => {
    const { app, cookie, catalogos } = await conSesion();

    const res = await request(app)
      .get('/api/v1/catalogos/cuentas?rutTitular=77654321-7')
      .set('Cookie', cookie);

    expect(res.body).toHaveLength(4);
    expect(catalogos.llamadas.cuentas[0]!.rutTitular).toBe('76123456-0');
  });

  it('Elena con Comercial Pacífico como empresa activa recibe solo su cuenta', async () => {
    const { app, cookie, catalogos } = await sesionDeElena([PACIFICO, ROBLES_ELENA]);

    const res = await request(app).get('/api/v1/catalogos/cuentas').set('Cookie', cookie);

    expect(res.body).toEqual([{ numero: '0022334455', moneda: 'CLP' }]);
    expect(catalogos.llamadas.cuentas[0]!.rutTitular).toBe('77654321-7');
  });

  it('Elena con Los Robles como empresa activa recibe las 4 de Los Robles', async () => {
    const { app, cookie } = await sesionDeElena([ROBLES_ELENA]);

    const res = await request(app).get('/api/v1/catalogos/cuentas').set('Cookie', cookie);

    expect(res.body).toHaveLength(4);
  });

  it('si el core no está disponible responde 503', async () => {
    const fallo = new ProblemaHttp(
      problema(
        503,
        'SERVICIO_NO_DISPONIBLE',
        'Servicio no disponible',
        'Intente nuevamente más tarde',
      ),
    );
    const { app, cookie } = await conSesion({ fallo });

    const res = await request(app).get('/api/v1/catalogos/cuentas').set('Cookie', cookie);

    expect(res.status).toBe(503);
    expect(res.body.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });
});
