import request from 'supertest';
import type { EmpresaDeUsuario, UsuarioAutenticado } from '../src/clients/usuariosClient';
import { componerDetalle, validarFiltroConsulta } from '../src/domain/consulta';
import { problema, ProblemaHttp } from '../src/domain/problema';
import {
  ANA,
  DETALLE_SERVICIO,
  LOS_ROBLES_ANA,
  PAGINA_OPERACIONES,
  PASSWORD,
  USUARIOS_LOS_ROBLES,
  cookieSesion,
  crearAppDePrueba,
  operacionesFalso,
  usuariosFalso,
} from './soporte';
import type { DetalleServicio, UsuarioDeEmpresa } from '../src/domain/consulta';

const ELENA_FIRMA: UsuarioAutenticado = { id: 'a-5', rut: '18765432-7', nombre: 'Elena Apoderada' };
const SOLO_FIRMAR: EmpresaDeUsuario = {
  ...LOS_ROBLES_ANA,
  tipo: 'APODERADO',
  funcionalidades: ['FIRMAR'],
};
const ID = DETALLE_SERVICIO.id as string;

async function sesionDe(
  rut: string,
  opciones: {
    fallo?: Error;
    detalle?: DetalleServicio | Error;
    usuariosEmpresa?: UsuarioDeEmpresa[] | Error;
  } = {},
) {
  const usuarios = usuariosFalso({
    usuarios: { [ANA.rut]: ANA, [ELENA_FIRMA.rut]: ELENA_FIRMA },
    empresas: { [ANA.id]: [LOS_ROBLES_ANA], [ELENA_FIRMA.id]: [SOLO_FIRMAR] },
    usuariosEmpresa: opciones.usuariosEmpresa,
  });
  const operaciones = operacionesFalso({ fallo: opciones.fallo, detalle: opciones.detalle });
  const app = crearAppDePrueba({ usuarios: usuarios.client, operaciones: operaciones.client });
  const login = await request(app).post('/api/v1/auth/login').send({ rut, password: PASSWORD });
  const cookie = cookieSesion(login.headers['set-cookie'])!.split(';')[0]!;
  const get = (ruta: string) =>
    request(app).get(`/api/v1/operaciones${ruta}`).set('Cookie', cookie);
  return { app, usuarios, operaciones, get };
}

describe('validarFiltroConsulta (spec HU-06)', () => {
  it('sin parámetros es un filtro vacío; ignora los desconocidos y los vacíos', () => {
    expect(validarFiltroConsulta({ otro: 'x', estado: '' })).toEqual({ ok: true, filtro: {} });
  });

  it('acepta todos los parámetros válidos, solo desde o solo hasta', () => {
    expect(
      validarFiltroConsulta({
        estado: 'FIRMADA',
        desde: '2026-12-01',
        hasta: '2026-12-31',
        pagina: '0',
        tamano: '50',
      }),
    ).toEqual({
      ok: true,
      filtro: {
        estado: 'FIRMADA',
        desde: '2026-12-01',
        hasta: '2026-12-31',
        pagina: '0',
        tamano: '50',
      },
    });
    expect(validarFiltroConsulta({ desde: '2026-12-01' }).ok).toBe(true);
    expect(validarFiltroConsulta({ hasta: '2026-12-01' }).ok).toBe(true);
  });

  it('rango de 366 días pasa y de 367 no (2028 es bisiesto)', () => {
    expect(validarFiltroConsulta({ desde: '2028-01-01', hasta: '2028-12-31' }).ok).toBe(true);
    expect(validarFiltroConsulta({ desde: '2028-01-01', hasta: '2029-01-01' }).ok).toBe(false);
  });

  it('informa todos los errores juntos, también un parámetro repetido', () => {
    const r = validarFiltroConsulta({
      estado: ['FIRMADA', 'LIBERADA'],
      desde: '2026-12-20',
      hasta: '2026-12-10',
      pagina: '-1',
      tamano: '51',
    });
    expect(r.ok).toBe(false);
    if (r.ok) return;
    expect(r.problema.codigo).toBe('SOLICITUD_INVALIDA');
    expect(r.problema.errores).toEqual([
      { campo: 'estado', codigo: 'VALOR_INVALIDO' },
      { campo: 'pagina', codigo: 'VALOR_INVALIDO' },
      { campo: 'tamano', codigo: 'VALOR_INVALIDO' },
      { campo: 'hasta', codigo: 'RANGO_INVALIDO' },
    ]);
  });

  it.each([['firmada'], ['PENDIENTE']])('estado %s es inválido', (estado) => {
    expect(validarFiltroConsulta({ estado }).ok).toBe(false);
  });

  it.each([['2026-02-30'], ['15-12-2026'], ['hoy']])('fecha %s es inválida', (desde) => {
    expect(validarFiltroConsulta({ desde }).ok).toBe(false);
  });

  it.each([['0'], ['abc'], ['1.5']])('tamaño %s es inválido', (tamano) => {
    expect(validarFiltroConsulta({ tamano }).ok).toBe(false);
  });
});

describe('componerDetalle (spec HU-06, D2)', () => {
  it('reemplaza los ids por {id, rut, nombre}; un evento sin usuario queda en null', () => {
    const d = componerDetalle(DETALLE_SERVICIO, USUARIOS_LOS_ROBLES);

    expect(d).not.toHaveProperty('usuarioRegistroId');
    expect(d.usuarioRegistro).toEqual({ id: 'a-1', rut: '12345678-5', nombre: 'Ana Delegada' });
    expect(d.usuarioLiberacion).toBeNull();
    expect(d.firmas.map((f) => f.usuario)).toEqual([
      { id: 'a-4', rut: '16482937-5', nombre: 'Diego Apoderado' },
      { id: 'a-3', rut: '15975346-8', nombre: 'Carla Apoderada' },
    ]);
    expect(d.firmas[0]).not.toHaveProperty('usuarioId');
    expect(d.historial.map((e) => e.usuario?.nombre ?? null)).toEqual([
      'Ana Delegada',
      'Carla Apoderada',
      null,
    ]);
  });

  it('sin usuarios (ms-usuarios caído) deja los nombres en null y en las firmas usa el RUT guardado', () => {
    const d = componerDetalle(DETALLE_SERVICIO, null);

    expect(d.usuarioRegistro).toEqual({ id: 'a-1', rut: null, nombre: null });
    expect(d.firmas[1]!.usuario).toEqual({ id: 'a-3', rut: '15975346-8', nombre: null });
  });

  it('un usuario que no está en la lista (desvinculado) queda sin nombre', () => {
    const d = componerDetalle(
      { ...DETALLE_SERVICIO, usuarioLiberacionId: 'a-99' },
      USUARIOS_LOS_ROBLES,
    );

    expect(d.usuarioLiberacion).toEqual({ id: 'a-99', rut: null, nombre: null });
  });
});

describe('GET /api/v1/operaciones (spec HU-06)', () => {
  it('lista con CONSULTAR, reenvía solo los parámetros conocidos y usa la empresa activa de la sesión', async () => {
    const { get, operaciones } = await sesionDe(ANA.rut);

    const r = await get('?estado=FIRMADA&desde=2026-12-01&otro=x&empresaId=ajena');

    expect(r.status).toBe(200);
    expect(r.body).toEqual(PAGINA_OPERACIONES);
    expect(operaciones.llamadas.listar).toHaveLength(1);
    expect(operaciones.llamadas.listar[0]!.filtro).toEqual({
      estado: 'FIRMADA',
      desde: '2026-12-01',
    });
    expect(operaciones.llamadas.listar[0]!.contexto.empresaId).toBe(LOS_ROBLES_ANA.empresaId);
  });

  it('query inválida → 400 sin llamar al servicio', async () => {
    const { get, operaciones } = await sesionDe(ANA.rut);

    const r = await get('?estado=FIRMADA&estado=LIBERADA&tamano=0');

    expect(r.status).toBe(400);
    expect(r.body.codigo).toBe('SOLICITUD_INVALIDA');
    expect(r.body.errores).toHaveLength(2);
    expect(operaciones.llamadas.listar).toHaveLength(0);
  });

  it('sin CONSULTAR → 403 antes de mirar la query', async () => {
    const { get, operaciones } = await sesionDe(ELENA_FIRMA.rut);

    const r = await get('?tamano=0');

    expect(r.status).toBe(403);
    expect(r.body.codigo).toBe('SIN_FUNCIONALIDAD');
    expect(operaciones.llamadas.listar).toHaveLength(0);
  });

  it('sin sesión → 401', async () => {
    const { app } = await sesionDe(ANA.rut);

    const r = await request(app).get('/api/v1/operaciones');

    expect(r.status).toBe(401);
    expect(r.body.codigo).toBe('NO_AUTENTICADO');
  });

  it('el servicio caído → 503', async () => {
    const caido = new ProblemaHttp(
      problema(
        503,
        'SERVICIO_NO_DISPONIBLE',
        'Servicio no disponible',
        'Intente nuevamente más tarde',
      ),
    );
    const { get } = await sesionDe(ANA.rut, { fallo: caido });

    expect((await get('')).status).toBe(503);
  });
});

describe('GET /api/v1/operaciones/:id (spec HU-06)', () => {
  it('detalle con los nombres de quien registró y firmó (E5, D2)', async () => {
    const { get, operaciones, usuarios } = await sesionDe(ANA.rut);

    const r = await get(`/${ID}`);

    expect(r.status).toBe(200);
    expect(operaciones.llamadas.detalle[0]!.id).toBe(ID);
    expect(usuarios.llamadas.usuariosDeEmpresa[0]!.empresaId).toBe(LOS_ROBLES_ANA.empresaId);
    expect(r.body.grupoFirmaCompleta).toBe('Directorio');
    expect(r.body.usuarioRegistro.nombre).toBe('Ana Delegada');
    expect(r.body.firmas.map((f: { usuario: { nombre: string } }) => f.usuario.nombre)).toEqual([
      'Diego Apoderado',
      'Carla Apoderada',
    ]);
    expect(r.body.historial[2].usuario).toBeNull();
    expect(r.body.cuentaCargo).toBe('0011223344');
    expect(r.body.cuentaAbono).toBe('987654321');
  });

  it('si ms-usuarios falla, el detalle se responde igual sin nombres', async () => {
    const caido = new ProblemaHttp(
      problema(503, 'SERVICIO_NO_DISPONIBLE', 'Servicio no disponible', 'x'),
    );
    const { get } = await sesionDe(ANA.rut, { usuariosEmpresa: caido });

    const r = await get(`/${ID}`);

    expect(r.status).toBe(200);
    expect(r.body.usuarioRegistro).toEqual({ id: 'a-1', rut: null, nombre: null });
    expect(r.body.firmas[0].usuario.rut).toBe('16482937-5');
  });

  it('404 del servicio se reenvía aunque ms-usuarios responda (E6)', async () => {
    const noEncontrada = new ProblemaHttp(
      problema(404, 'OPERACION_NO_ENCONTRADA', 'Operación no encontrada', 'La operación no existe'),
    );
    const { get } = await sesionDe(ANA.rut, { detalle: noEncontrada });

    const r = await get(`/${ID}`);

    expect(r.status).toBe(404);
    expect(r.body.codigo).toBe('OPERACION_NO_ENCONTRADA');
  });

  it.each([['123'], ['no-es-un-uuid'], [ID.replace(/-/g, '')]])(
    'id %s que no es UUID → 404 sin llamar a los servicios',
    async (id) => {
      const { get, operaciones, usuarios } = await sesionDe(ANA.rut);

      const r = await get(`/${id}`);

      expect(r.status).toBe(404);
      expect(r.body.codigo).toBe('OPERACION_NO_ENCONTRADA');
      expect(operaciones.llamadas.detalle).toHaveLength(0);
      expect(usuarios.llamadas.usuariosDeEmpresa).toHaveLength(0);
    },
  );

  it('sin CONSULTAR → 403 sin llamar a los servicios', async () => {
    const { get, operaciones } = await sesionDe(ELENA_FIRMA.rut);

    const r = await get(`/${ID}`);

    expect(r.status).toBe(403);
    expect(operaciones.llamadas.detalle).toHaveLength(0);
  });

  it('las bandejas no las captura el detalle', async () => {
    const { get, operaciones } = await sesionDe(ANA.rut);

    expect((await get('/bandeja-liberacion')).status).toBe(200);
    expect(operaciones.llamadas.detalle).toHaveLength(0);
  });

  it('la bandeja de firma tampoco la captura el detalle', async () => {
    const { get, operaciones } = await sesionDe(ELENA_FIRMA.rut);

    expect((await get('/bandeja-firma')).status).toBe(200);
    expect(operaciones.llamadas.detalle).toHaveLength(0);
  });
});
