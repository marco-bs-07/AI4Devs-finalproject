import request from 'supertest';
import pino from 'pino';
import { Writable } from 'node:stream';
import { crearApp } from '../src/app';
import type { EmpresaDeUsuario, UsuarioAutenticado } from '../src/clients/usuariosClient';
import { problema, ProblemaHttp } from '../src/domain/problema';
import { crearGestorSesion } from '../src/seguridad/gestorSesion';
import {
  ANA,
  FILA_BANDEJA,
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
const FELIPE: UsuarioAutenticado = { id: 'a-6', rut: '9876543-3', nombre: 'Felipe Apoderado' };
const DANI: UsuarioAutenticado = { id: 'a-9', rut: '11111111-1', nombre: 'Delegada con FIRMAR' };
const LOS_ROBLES_CARLA: EmpresaDeUsuario = {
  ...LOS_ROBLES_ANA,
  tipo: 'APODERADO',
  funcionalidades: ['CONSULTAR', 'FIRMAR', 'LIBERAR'],
};
/** Apoderado sin FIRMAR y delegado con FIRMAR: los dos sin permiso para firmar (RN-07 y RN-08). */
const APODERADO_SIN_FIRMAR: EmpresaDeUsuario = {
  ...LOS_ROBLES_CARLA,
  funcionalidades: ['CONSULTAR'],
};
const DELEGADO_CON_FIRMAR: EmpresaDeUsuario = {
  ...LOS_ROBLES_ANA,
  funcionalidades: ['FIRMAR', 'REGISTRAR'],
};

const USUARIOS = {
  [ANA.rut]: ANA,
  [CARLA.rut]: CARLA,
  [FELIPE.rut]: FELIPE,
  [DANI.rut]: DANI,
};
const EMPRESAS = {
  [ANA.id]: [LOS_ROBLES_ANA],
  [CARLA.id]: [LOS_ROBLES_CARLA],
  [FELIPE.id]: [APODERADO_SIN_FIRMAR],
  [DANI.id]: [DELEGADO_CON_FIRMAR],
};

const ID1 = '0f000000-0000-4000-8000-000000000001';
const ID2 = '0f000000-0000-4000-8000-000000000003';
const ids = (n: number) =>
  Array.from({ length: n }, (_, i) => `0f000000-0000-4000-8000-${String(i).padStart(12, '0')}`);

async function sesionDe(
  rut: string,
  opciones: { totpValido?: boolean | Error; falloOperaciones?: Error } = {},
) {
  const usuarios = usuariosFalso({
    usuarios: USUARIOS,
    empresas: EMPRESAS,
    totpValido: opciones.totpValido,
  });
  const operaciones = operacionesFalso({ fallo: opciones.falloOperaciones });
  const app = crearAppDePrueba({ usuarios: usuarios.client, operaciones: operaciones.client });
  const login = await request(app).post('/api/v1/auth/login').send({ rut, password: PASSWORD });
  const cookie = cookieSesion(login.headers['set-cookie'])!.split(';')[0]!;
  const firmar = (cuerpo: unknown) =>
    request(app)
      .post('/api/v1/operaciones/firmas')
      .set('Cookie', cookie)
      .send(cuerpo as object);
  const bandeja = () => request(app).get('/api/v1/operaciones/bandeja-firma').set('Cookie', cookie);
  return { app, cookie, usuarios, operaciones, firmar, bandeja };
}

describe('POST /api/v1/operaciones/firmas (spec HU-04, T13, T22, T26)', () => {
  it('sin sesión → 401 NO_AUTENTICADO sin validar el TOTP', async () => {
    const usuarios = usuariosFalso();
    const res = await request(crearAppDePrueba({ usuarios: usuarios.client }))
      .post('/api/v1/operaciones/firmas')
      .send({ operacionIds: [ID1], codigoTotp: '123456' });

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('NO_AUTENTICADO');
    expect(usuarios.llamadas.validarTotp).toHaveLength(0);
  });

  it.each([
    ['delegada sin FIRMAR (Ana)', ANA.rut],
    ['apoderado sin FIRMAR', FELIPE.rut],
    ['delegado con FIRMAR', DANI.rut],
  ])('%s → 403 SIN_FUNCIONALIDAD sin validar el TOTP ni llamar al servicio', async (_n, rut) => {
    const { firmar, bandeja, usuarios, operaciones } = await sesionDe(rut);

    // Aunque el cuerpo sea inválido: la autorización va primero
    for (const cuerpo of [{ operacionIds: [ID1], codigoTotp: '123456' }, { operacionIds: 'x' }]) {
      const res = await firmar(cuerpo);
      expect(res.status).toBe(403);
      expect(res.body.codigo).toBe('SIN_FUNCIONALIDAD');
    }
    const resBandeja = await bandeja();
    expect(resBandeja.status).toBe(403);
    expect(resBandeja.body.codigo).toBe('SIN_FUNCIONALIDAD');
    expect(usuarios.llamadas.validarTotp).toHaveLength(0);
    expect(operaciones.llamadas.firmar).toHaveLength(0);
    expect(operaciones.llamadas.bandejaFirma).toHaveLength(0);
  });

  it('firma feliz: valida el TOTP con el contexto de Carla y llama al servicio solo con los IDs', async () => {
    const { firmar, usuarios, operaciones } = await sesionDe(CARLA.rut);

    const res = await firmar({ operacionIds: [ID1, ID2], codigoTotp: '123456', extra: 'x' });

    expect(res.status).toBe(200);
    expect(res.body.resumen).toEqual({ total: 2, exitosas: 2, rechazadas: 0 });
    expect(res.body.resultados).toHaveLength(2);
    expect(usuarios.llamadas.validarTotp).toEqual([
      {
        contexto: {
          usuarioId: CARLA.id,
          rut: CARLA.rut,
          empresaId: LOS_ROBLES_CARLA.empresaId,
          empresaRut: LOS_ROBLES_CARLA.rut,
          tipo: 'APODERADO',
          funcionalidades: LOS_ROBLES_CARLA.funcionalidades,
        },
        codigo: '123456',
      },
    ]);
    expect(operaciones.llamadas.firmar).toHaveLength(1);
    expect(operaciones.llamadas.firmar[0]!.operacionIds).toEqual([ID1, ID2]);
    expect(operaciones.llamadas.firmar[0]!.contexto.usuarioId).toBe(CARLA.id);
  });

  it('TOTP inválido → 401 TOTP_INVALIDO "Clave dinámica inválida" sin llamar a ms-operaciones', async () => {
    const { firmar, operaciones } = await sesionDe(CARLA.rut, { totpValido: false });

    const res = await firmar({ operacionIds: [ID1], codigoTotp: '000000' });

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('TOTP_INVALIDO');
    expect(res.body.detail).toBe('Clave dinámica inválida');
    expect(res.headers['content-type']).toContain('application/problem+json');
    // La sesión no se pierde: sigue pudiendo consultar la bandeja
    expect(operaciones.llamadas.firmar).toHaveLength(0);
  });

  it.each([
    ['vacío', []],
    ['11 operaciones', ids(11)],
    ['repetidas', [ID1, ID1]],
    ['repetidas con distinta capitalización', [ID1, ID1.toUpperCase()]],
    ['no UUID', ['op-1']],
    ['número', [1]],
    ['no lista', ID1],
    ['ausente', undefined],
  ])('lote %s → 400 LOTE_INVALIDO sin validar el TOTP', async (_n, operacionIds) => {
    const { firmar, usuarios, operaciones } = await sesionDe(CARLA.rut);

    const res = await firmar({ operacionIds, codigoTotp: '123456' });

    expect(res.status).toBe(400);
    expect(res.body.codigo).toBe('LOTE_INVALIDO');
    expect(res.body.errores).toEqual([{ campo: 'operacionIds', codigo: 'LOTE_INVALIDO' }]);
    expect(usuarios.llamadas.validarTotp).toHaveLength(0);
    expect(operaciones.llamadas.firmar).toHaveLength(0);
  });

  it('lote de 1 y de 10 son válidos', async () => {
    const { firmar } = await sesionDe(CARLA.rut);

    expect((await firmar({ operacionIds: ids(1), codigoTotp: '123456' })).status).toBe(200);
    expect((await firmar({ operacionIds: ids(10), codigoTotp: '123456' })).status).toBe(200);
  });

  it('11 IDs y un TOTP inválido a la vez → LOTE_INVALIDO (el lote se valida primero)', async () => {
    const { firmar, usuarios } = await sesionDe(CARLA.rut);

    const res = await firmar({ operacionIds: ids(11), codigoTotp: 'abc' });

    expect(res.body.codigo).toBe('LOTE_INVALIDO');
    expect(usuarios.llamadas.validarTotp).toHaveLength(0);
  });

  it.each([
    ['ausente', undefined, 'OBLIGATORIO'],
    ['null', null, 'OBLIGATORIO'],
    ['vacío', '', 'OBLIGATORIO'],
    ['número', 123456, 'VALOR_INVALIDO'],
    ['5 dígitos', '12345', 'VALOR_INVALIDO'],
    ['7 dígitos', '1234567', 'VALOR_INVALIDO'],
    ['con espacios', ' 123456', 'VALOR_INVALIDO'],
    ['letras', 'abcdef', 'VALOR_INVALIDO'],
  ])(
    'codigoTotp %s → 400 SOLICITUD_INVALIDA (%s) sin validar el TOTP',
    async (_n, codigoTotp, codigo) => {
      const { firmar, usuarios } = await sesionDe(CARLA.rut);

      const res = await firmar({ operacionIds: [ID1], codigoTotp });

      expect(res.status).toBe(400);
      expect(res.body.codigo).toBe('SOLICITUD_INVALIDA');
      expect(res.body.errores).toEqual([{ campo: 'codigoTotp', codigo }]);
      expect(usuarios.llamadas.validarTotp).toHaveLength(0);
    },
  );

  it('"012345" conserva el cero a la izquierda', async () => {
    const { firmar, usuarios } = await sesionDe(CARLA.rut, { totpValido: true });

    await firmar({ operacionIds: [ID1], codigoTotp: '012345' });

    expect(usuarios.llamadas.validarTotp[0]!.codigo).toBe('012345');
  });

  it('ms-usuarios falla al validar → 503 sin llamar a ms-operaciones', async () => {
    const caida = new ProblemaHttp(
      problema(503, 'SERVICIO_NO_DISPONIBLE', 'Servicio no disponible'),
      'ms-usuarios: sin respuesta',
    );
    const { firmar, operaciones } = await sesionDe(CARLA.rut, { totpValido: caida });

    const res = await firmar({ operacionIds: [ID1], codigoTotp: '123456' });

    expect(res.status).toBe(503);
    expect(res.body.codigo).toBe('SERVICIO_NO_DISPONIBLE');
    expect(operaciones.llamadas.firmar).toHaveLength(0);
  });

  it('ms-operaciones falla después del TOTP → 503', async () => {
    const caida = new ProblemaHttp(
      problema(503, 'SERVICIO_NO_DISPONIBLE', 'Servicio no disponible'),
      'ms-operaciones: sin respuesta',
    );
    const { firmar } = await sesionDe(CARLA.rut, { falloOperaciones: caida });

    const res = await firmar({ operacionIds: [ID1], codigoTotp: '123456' });

    expect(res.status).toBe(503);
  });

  it('el código TOTP no aparece en los logs', async () => {
    let salida = '';
    const destino = new Writable({
      write(chunk, _e, cb) {
        salida += chunk.toString();
        cb();
      },
    });
    const { reloj } = relojManual();
    const usuarios = usuariosFalso({ usuarios: USUARIOS, empresas: EMPRESAS, totpValido: false });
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

    const res = await request(app)
      .post('/api/v1/operaciones/firmas')
      .set('Cookie', cookie)
      .send({ operacionIds: [ID1], codigoTotp: '864209' });

    expect(res.status).toBe(401);
    expect(salida).toContain('/api/v1/operaciones/firmas');
    expect(salida).not.toContain('864209');
  });
});

describe('GET /api/v1/operaciones/bandeja-firma (spec HU-04)', () => {
  it('Carla recibe la bandeja de ms-operaciones con su contexto', async () => {
    const { bandeja, operaciones } = await sesionDe(CARLA.rut);

    const res = await bandeja();

    expect(res.status).toBe(200);
    expect(res.body).toEqual([FILA_BANDEJA]);
    expect(operaciones.llamadas.bandejaFirma).toHaveLength(1);
    expect(operaciones.llamadas.bandejaFirma[0]!).toMatchObject({
      usuarioId: CARLA.id,
      tipo: 'APODERADO',
    });
  });

  it('sin sesión → 401', async () => {
    const res = await request(crearAppDePrueba()).get('/api/v1/operaciones/bandeja-firma');

    expect(res.status).toBe(401);
  });
});
