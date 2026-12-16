import request from 'supertest';
import { problema, ProblemaHttp } from '../src/domain/problema';
import {
  ANA,
  LOS_ROBLES_ANA,
  PASSWORD,
  cookieSesion,
  crearAppDePrueba,
  operacionesFalso,
  usuariosFalso,
} from './soporte';

const VALIDO = {
  cuentaCargo: '0011223344',
  rutBeneficiario: '76543210-3',
  nombreBeneficiario: 'Servicios Andes SpA',
  bancoAbonoCodigo: '102',
  cuentaAbono: '987654321',
  monto: 120_000_000,
  fechaCurse: '2026-12-15',
  glosa: 'Pago proveedor',
};

async function conSesion(opciones: { funcionalidades?: string[]; fallo?: Error } = {}) {
  const operaciones = operacionesFalso({ fallo: opciones.fallo });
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
  const app = crearAppDePrueba({ operaciones: operaciones.client, usuarios: usuarios.client });
  const login = await request(app)
    .post('/api/v1/auth/login')
    .send({ rut: '12.345.678-5', password: PASSWORD });
  const cookie = cookieSesion(login.headers['set-cookie'])!.split(';')[0]!;
  const registrar = (cuerpo: unknown) =>
    request(app)
      .post('/api/v1/operaciones')
      .set('Cookie', cookie)
      .send(cuerpo as object);
  return { app, cookie, operaciones, registrar };
}

describe('POST /api/v1/operaciones (spec HU-03, T8)', () => {
  it('sin sesión → 401 sin llamar al servicio', async () => {
    const operaciones = operacionesFalso();
    const res = await request(crearAppDePrueba({ operaciones: operaciones.client }))
      .post('/api/v1/operaciones')
      .send(VALIDO);

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('NO_AUTENTICADO');
    expect(operaciones.llamadas.registrar).toHaveLength(0);
  });

  it('sin REGISTRAR → 403 SIN_FUNCIONALIDAD sin llamar al servicio, aunque el cuerpo sea inválido', async () => {
    const { registrar, operaciones } = await conSesion({
      funcionalidades: ['FIRMAR', 'CONSULTAR'],
    });

    for (const cuerpo of [VALIDO, { monto: 'x' }]) {
      const res = await registrar(cuerpo);
      expect(res.status).toBe(403);
      expect(res.body.codigo).toBe('SIN_FUNCIONALIDAD');
    }
    expect(operaciones.llamadas.registrar).toHaveLength(0);
  });

  it('registro feliz: 201 con la operación y el contexto de la sesión (con empresaRut)', async () => {
    const { registrar, operaciones } = await conSesion();

    const res = await registrar(VALIDO);

    expect(res.status).toBe(201);
    // HU-06: indica dónde consultar la operación
    expect(res.headers.location).toBe(`/api/v1/operaciones/${res.body.id}`);
    expect(res.body).toMatchObject({
      numero: 1000,
      estado: 'REGISTRADA',
      bancoAbonoNombre: 'Banco Cordillera',
    });
    expect(operaciones.llamadas.registrar[0]!.contexto).toEqual({
      usuarioId: ANA.id,
      rut: ANA.rut,
      empresaId: LOS_ROBLES_ANA.empresaId,
      empresaRut: '76123456-0',
      tipo: 'DELEGADO',
      funcionalidades: LOS_ROBLES_ANA.funcionalidades,
    });
    expect(operaciones.llamadas.registrar[0]!.cuerpo).toEqual(VALIDO);
  });

  it('normaliza el RUT con puntos y k, limpia el nombre y la glosa vacía, y elimina campos extra', async () => {
    const { registrar, operaciones } = await conSesion();

    const res = await registrar({
      ...VALIDO,
      rutBeneficiario: '10.000.013-k',
      nombreBeneficiario: '  Servicios Andes  ',
      glosa: '   ',
      estado: 'LIBERADA',
      empresaId: 'e-2',
      usuarioRegistroId: 'otro',
      numero: 1,
    });

    expect(res.status).toBe(201);
    expect(operaciones.llamadas.registrar[0]!.cuerpo).toEqual({
      ...VALIDO,
      rutBeneficiario: '10000013-K',
      nombreBeneficiario: 'Servicios Andes',
      glosa: undefined,
    });
  });

  it.each([
    ['cuentaCargo', undefined, 'OBLIGATORIO'],
    ['cuentaCargo', '', 'OBLIGATORIO'],
    ['cuentaCargo', '12a4', 'VALOR_INVALIDO'],
    ['cuentaCargo', '1'.repeat(21), 'VALOR_INVALIDO'],
    ['cuentaCargo', 1234, 'VALOR_INVALIDO'],
    ['cuentaAbono', null, 'OBLIGATORIO'],
    ['nombreBeneficiario', '   ', 'OBLIGATORIO'],
    ['nombreBeneficiario', 'A', 'LONGITUD_INVALIDA'],
    ['nombreBeneficiario', 'N'.repeat(121), 'LONGITUD_INVALIDA'],
    ['bancoAbonoCodigo', '10', 'VALOR_INVALIDO'],
    ['bancoAbonoCodigo', 102, 'VALOR_INVALIDO'],
    ['fechaCurse', '2026-02-30', 'VALOR_INVALIDO'],
    ['fechaCurse', '2026-12-15T10:00:00', 'VALOR_INVALIDO'],
    ['glosa', 'G'.repeat(101), 'LONGITUD_INVALIDA'],
    ['glosa', 42, 'VALOR_INVALIDO'],
    ['monto', undefined, 'OBLIGATORIO'],
    ['nombreBeneficiario', 'Servicios\u0000Andes', 'VALOR_INVALIDO'],
    ['nombreBeneficiario', 'Servicios\nAndes', 'VALOR_INVALIDO'],
    ['glosa', 'Pago\tproveedor', 'VALOR_INVALIDO'],
  ])('%s = %p → SOLICITUD_INVALIDA con {%s, %s}', async (campo, valor, codigo) => {
    const { registrar, operaciones } = await conSesion();

    const res = await registrar({ ...VALIDO, [campo]: valor });

    expect(res.status).toBe(400);
    expect(res.body.codigo).toBe('SOLICITUD_INVALIDA');
    expect(res.body.errores).toEqual([{ campo, codigo }]);
    expect(operaciones.llamadas.registrar).toHaveLength(0);
  });

  it.each([0, -1, 1.5, '120000000', 1_000_000_000_000_000, true])(
    'monto %p → 400 MONTO_INVALIDO como código principal',
    async (monto) => {
      const { registrar } = await conSesion();
      const res = await registrar({ ...VALIDO, monto });

      expect(res.status).toBe(400);
      expect(res.body.codigo).toBe('MONTO_INVALIDO');
      expect(res.body.errores).toEqual([{ campo: 'monto', codigo: 'MONTO_INVALIDO' }]);
    },
  );

  it('bordes válidos: monto 1 y máximo, nombre de 2 y 120, glosa de 100, cuentas de 1 y 20 dígitos', async () => {
    const { registrar } = await conSesion();
    for (const cambio of [
      { monto: 1 },
      { monto: 999_999_999_999_999 },
      { monto: 5_000_000_000 },
      { nombreBeneficiario: 'AB' },
      { nombreBeneficiario: 'N'.repeat(120) },
      { glosa: 'G'.repeat(100) },
      { cuentaCargo: '1', cuentaAbono: '9'.repeat(20) },
    ]) {
      expect((await registrar({ ...VALIDO, ...cambio })).status).toBe(201);
    }
  });

  it('120000000.0 y 1e3 son enteros tras JSON.parse: se reenvían normalizados (120000000 y 1000)', async () => {
    const { app, cookie, operaciones } = await conSesion();
    for (const [texto, esperado] of [
      ['120000000.0', 120000000],
      ['1e3', 1000],
    ] as const) {
      const json = JSON.stringify({ ...VALIDO, monto: 0 }).replace('"monto":0', `"monto":${texto}`);
      const res = await request(app)
        .post('/api/v1/operaciones')
        .set('Cookie', cookie)
        .set('Content-Type', 'application/json')
        .send(json);
      expect(res.status).toBe(201);
      expect(operaciones.llamadas.registrar.at(-1)!.cuerpo.monto).toBe(esperado);
    }
  });

  it('RUT inválido → 400 RUT_INVALIDO como código principal', async () => {
    const { registrar } = await conSesion();
    const res = await registrar({ ...VALIDO, rutBeneficiario: '76.543.210-9' });

    expect(res.status).toBe(400);
    expect(res.body.codigo).toBe('RUT_INVALIDO');
    expect(res.body.errores).toEqual([{ campo: 'rutBeneficiario', codigo: 'RUT_INVALIDO' }]);
  });

  it('varios errores → SOLICITUD_INVALIDA con todos', async () => {
    const { registrar } = await conSesion();
    const res = await registrar({ ...VALIDO, rutBeneficiario: '1-2', monto: 0, cuentaCargo: '' });

    expect(res.status).toBe(400);
    expect(res.body.codigo).toBe('SOLICITUD_INVALIDA');
    expect(res.body.errores).toEqual(
      expect.arrayContaining([
        { campo: 'cuentaCargo', codigo: 'OBLIGATORIO' },
        { campo: 'rutBeneficiario', codigo: 'RUT_INVALIDO' },
        { campo: 'monto', codigo: 'MONTO_INVALIDO' },
      ]),
    );
    expect(res.body.errores).toHaveLength(3);
  });

  it('un cuerpo que no es objeto → 400', async () => {
    const { registrar } = await conSesion();
    const res = await registrar([VALIDO]);
    expect(res.status).toBe(400);
    expect(res.body.codigo).toBe('SOLICITUD_INVALIDA');
  });

  it.each([
    [
      problema(422, 'CUENTA_NO_PERTENECE', 'T', undefined, [
        { campo: 'cuentaCargo', codigo: 'CUENTA_NO_PERTENECE' },
      ]),
    ],
    [
      problema(422, 'CORTE_HORARIO', 'T', undefined, [
        { campo: 'fechaCurse', codigo: 'CORTE_HORARIO' },
      ]),
    ],
    [
      problema(400, 'FECHA_NO_HABIL', 'T', undefined, [
        { campo: 'fechaCurse', codigo: 'FECHA_NO_HABIL' },
      ]),
    ],
    [problema(403, 'SIN_FUNCIONALIDAD', 'T')],
    [problema(503, 'SERVICIO_NO_DISPONIBLE', 'T')],
  ])('reenvía el problema del servicio: $codigo', async (p) => {
    const { registrar } = await conSesion({ fallo: new ProblemaHttp(p) });
    const res = await registrar(VALIDO);

    expect(res.status).toBe(p.status);
    expect(res.headers['content-type']).toMatch(/application\/problem\+json/);
    expect(res.body).toEqual(p);
  });

  it.each(['put', 'patch', 'delete'] as const)('%s → 404 (RN-22)', async (metodo) => {
    const { app, cookie } = await conSesion();
    const res = await request(app)
      [metodo]('/api/v1/operaciones')
      .set('Cookie', cookie)
      .send(VALIDO);
    expect(res.status).toBe(404);
  });
});
