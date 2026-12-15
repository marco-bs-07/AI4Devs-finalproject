import request from 'supertest';
import type { EmpresaDeUsuario, UsuarioAutenticado } from '../src/clients/usuariosClient';
import { problema, ProblemaHttp } from '../src/domain/problema';
import {
  ANA,
  BANDEJA_LIBERACION,
  LOS_ROBLES_ANA,
  PASSWORD,
  cookieSesion,
  crearAppDePrueba,
  operacionesFalso,
  usuariosFalso,
} from './soporte';

const CARLA: UsuarioAutenticado = { id: 'a-3', rut: '15975346-8', nombre: 'Carla Apoderada' };
const BRUNO: UsuarioAutenticado = { id: 'a-2', rut: '13579246-2', nombre: 'Bruno Apoderado' };
const DANI: UsuarioAutenticado = { id: 'a-9', rut: '11111111-1', nombre: 'Delegada sin LIBERAR' };
const LOS_ROBLES_CARLA: EmpresaDeUsuario = {
  ...LOS_ROBLES_ANA,
  tipo: 'APODERADO',
  funcionalidades: ['CONSULTAR', 'FIRMAR', 'LIBERAR'],
};
const APODERADO_SIN_LIBERAR: EmpresaDeUsuario = {
  ...LOS_ROBLES_CARLA,
  funcionalidades: ['CONSULTAR', 'FIRMAR'],
};
const DELEGADO_SIN_LIBERAR: EmpresaDeUsuario = {
  ...LOS_ROBLES_ANA,
  funcionalidades: ['REGISTRAR', 'CONSULTAR'],
};

const USUARIOS = { [ANA.rut]: ANA, [CARLA.rut]: CARLA, [BRUNO.rut]: BRUNO, [DANI.rut]: DANI };
const EMPRESAS = {
  [ANA.id]: [LOS_ROBLES_ANA],
  [CARLA.id]: [LOS_ROBLES_CARLA],
  [BRUNO.id]: [APODERADO_SIN_LIBERAR],
  [DANI.id]: [DELEGADO_SIN_LIBERAR],
};

const ID1 = '0e000000-0000-4000-8000-000000000001';
const ID2 = '0e000000-0000-4000-8000-000000000002';
const ids = (n: number) =>
  Array.from({ length: n }, (_, i) => `0e000000-0000-4000-8000-${String(i).padStart(12, '0')}`);

async function sesionDe(rut: string, opciones: { falloOperaciones?: Error } = {}) {
  const usuarios = usuariosFalso({ usuarios: USUARIOS, empresas: EMPRESAS });
  const operaciones = operacionesFalso({ fallo: opciones.falloOperaciones });
  const app = crearAppDePrueba({ usuarios: usuarios.client, operaciones: operaciones.client });
  const login = await request(app).post('/api/v1/auth/login').send({ rut, password: PASSWORD });
  const cookie = cookieSesion(login.headers['set-cookie'])!.split(';')[0]!;
  const liberar = (cuerpo: unknown) =>
    request(app)
      .post('/api/v1/operaciones/liberaciones')
      .set('Cookie', cookie)
      .send(cuerpo as object);
  const bandeja = () =>
    request(app).get('/api/v1/operaciones/bandeja-liberacion').set('Cookie', cookie);
  return { usuarios, operaciones, liberar, bandeja };
}

const caida = () =>
  new ProblemaHttp(
    problema(503, 'SERVICIO_NO_DISPONIBLE', 'Servicio no disponible'),
    'ms-operaciones: sin respuesta',
  );

describe('POST /api/v1/operaciones/liberaciones (spec HU-05, T8, T15)', () => {
  it('F1 · sin sesión → 401 NO_AUTENTICADO', async () => {
    const operaciones = operacionesFalso();
    const app = crearAppDePrueba({ operaciones: operaciones.client });

    const res = await request(app)
      .post('/api/v1/operaciones/liberaciones')
      .send({ operacionIds: [ID1] });
    const resBandeja = await request(app).get('/api/v1/operaciones/bandeja-liberacion');

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('NO_AUTENTICADO');
    expect(resBandeja.status).toBe(401);
    expect(operaciones.llamadas.liberar).toHaveLength(0);
  });

  it.each([
    ['apoderado sin LIBERAR (Bruno)', BRUNO.rut],
    ['delegada sin LIBERAR', DANI.rut],
  ])('F2 · %s → 403 SIN_FUNCIONALIDAD sin llamar al servicio', async (_n, rut) => {
    const { liberar, bandeja, operaciones } = await sesionDe(rut);

    // La autorización va antes que el lote: también con un cuerpo inválido
    for (const cuerpo of [{ operacionIds: [ID1] }, { operacionIds: 'x' }]) {
      const res = await liberar(cuerpo);
      expect(res.status).toBe(403);
      expect(res.body.codigo).toBe('SIN_FUNCIONALIDAD');
    }
    const resBandeja = await bandeja();
    expect(resBandeja.status).toBe(403);
    expect(resBandeja.body.codigo).toBe('SIN_FUNCIONALIDAD');
    expect(operaciones.llamadas.liberar).toHaveLength(0);
    expect(operaciones.llamadas.bandejaLiberacion).toHaveLength(0);
  });

  it.each([
    ['Ana, delegada con LIBERAR', ANA, LOS_ROBLES_ANA],
    ['Carla, apoderada con LIBERAR', CARLA, LOS_ROBLES_CARLA],
  ])('F3 · %s puede liberar (sin restricción de apoderado)', async (_n, usuario, empresa) => {
    const { liberar, operaciones } = await sesionDe(usuario.rut);

    const res = await liberar({ operacionIds: [ID1, ID2] });

    expect(res.status).toBe(200);
    expect(res.body.resumen).toEqual({ total: 2, exitosas: 2, rechazadas: 0 });
    expect(res.body.resultados[0]).toEqual({
      operacionId: ID1,
      numero: 1010,
      resultado: 'LIBERADA',
      estado: 'LIBERADA',
      estadoCargo: 'APLICADO',
      fechaCurse: '2026-12-14',
      codigoError: null,
      mensaje: null,
    });
    expect(operaciones.llamadas.liberar).toHaveLength(1);
    expect(operaciones.llamadas.liberar[0]!.operacionIds).toEqual([ID1, ID2]);
    expect(operaciones.llamadas.liberar[0]!.contexto).toEqual({
      usuarioId: usuario.id,
      rut: usuario.rut,
      empresaId: empresa.empresaId,
      empresaRut: empresa.rut,
      tipo: empresa.tipo,
      funcionalidades: empresa.funcionalidades,
    });
  });

  it.each([
    ['vacío', []],
    ['11 operaciones', ids(11)],
    ['repetidas', [ID1, ID1]],
    ['repetidas con distinta capitalización', [ID1, ID1.toUpperCase()]],
    ['no UUID', ['op-1']],
    ['nulo', [null]],
    ['no lista', ID1],
    ['ausente', undefined],
  ])('F4 · lote %s → 400 LOTE_INVALIDO sin llamar al servicio', async (_n, operacionIds) => {
    const { liberar, operaciones } = await sesionDe(ANA.rut);

    const res = await liberar({ operacionIds });

    expect(res.status).toBe(400);
    expect(res.body.codigo).toBe('LOTE_INVALIDO');
    expect(res.body.errores).toEqual([{ campo: 'operacionIds', codigo: 'LOTE_INVALIDO' }]);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(operaciones.llamadas.liberar).toHaveLength(0);
  });

  it('lotes de 1 y de 10 son válidos', async () => {
    const { liberar } = await sesionDe(ANA.rut);

    expect((await liberar({ operacionIds: ids(1) })).status).toBe(200);
    expect((await liberar({ operacionIds: ids(10) })).status).toBe(200);
  });

  it('F5 · sin TOTP (RN-15): un codigoTotp u otros campos se ignoran y no se valida nada en ms-usuarios', async () => {
    const { liberar, usuarios, operaciones } = await sesionDe(ANA.rut);

    const res = await liberar({ operacionIds: [ID1], codigoTotp: 'abc', usuarioId: 'otro' });

    expect(res.status).toBe(200);
    expect(usuarios.llamadas.validarTotp).toHaveLength(0);
    expect(operaciones.llamadas.liberar[0]!.operacionIds).toEqual([ID1]);
    expect(operaciones.llamadas.liberar[0]!.contexto.usuarioId).toBe(ANA.id);
  });

  it('ms-operaciones caído → 503 SERVICIO_NO_DISPONIBLE', async () => {
    const { liberar, bandeja } = await sesionDe(ANA.rut, { falloOperaciones: caida() });

    const res = await liberar({ operacionIds: [ID1] });
    const resBandeja = await bandeja();

    expect(res.status).toBe(503);
    expect(res.body.codigo).toBe('SERVICIO_NO_DISPONIBLE');
    expect(resBandeja.status).toBe(503);
  });
});

describe('GET /api/v1/operaciones/bandeja-liberacion (spec HU-05)', () => {
  it('Ana recibe la bandeja con los saldos y el aviso de corte, con su contexto', async () => {
    const { bandeja, operaciones } = await sesionDe(ANA.rut);

    const res = await bandeja();

    expect(res.status).toBe(200);
    expect(res.body).toEqual(BANDEJA_LIBERACION);
    expect(operaciones.llamadas.bandejaLiberacion).toHaveLength(1);
    expect(operaciones.llamadas.bandejaLiberacion[0]!).toMatchObject({
      usuarioId: ANA.id,
      tipo: 'DELEGADO',
    });
  });
});
