import request from 'supertest';
import type { EmpresaDeUsuario, UsuarioAutenticado } from '../src/clients/usuariosClient';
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

const CARLA: UsuarioAutenticado = { id: 'a-3', rut: '15975346-8', nombre: 'Carla Apoderada' };
const LOS_ROBLES_CARLA: EmpresaDeUsuario = {
  ...LOS_ROBLES_ANA,
  tipo: 'APODERADO',
  funcionalidades: ['CONSULTAR', 'FIRMAR', 'LIBERAR'],
};
const ID = '0e000000-0000-4000-8000-000000000001';

async function sesionDe(rut: string, anulacion?: Error) {
  const usuarios = usuariosFalso({
    usuarios: { [ANA.rut]: ANA, [CARLA.rut]: CARLA },
    empresas: { [ANA.id]: [LOS_ROBLES_ANA], [CARLA.id]: [LOS_ROBLES_CARLA] },
  });
  const operaciones = operacionesFalso({ anulacion });
  const app = crearAppDePrueba({ usuarios: usuarios.client, operaciones: operaciones.client });
  const login = await request(app).post('/api/v1/auth/login').send({ rut, password: PASSWORD });
  const cookie = cookieSesion(login.headers['set-cookie'])!.split(';')[0]!;
  const anular = (id: string, cuerpo?: object) => {
    const r = request(app).post(`/api/v1/operaciones/${id}/anulacion`).set('Cookie', cookie);
    return cuerpo ? r.send(cuerpo) : r;
  };
  return { operaciones, anular };
}

describe('POST /api/v1/operaciones/:id/anulacion (spec HU-07)', () => {
  it('sin sesión → 401 NO_AUTENTICADO sin llamar al servicio', async () => {
    const operaciones = operacionesFalso();
    const app = crearAppDePrueba({ operaciones: operaciones.client });

    const res = await request(app).post(`/api/v1/operaciones/${ID}/anulacion`);

    expect(res.status).toBe(401);
    expect(res.body.codigo).toBe('NO_AUTENTICADO');
    expect(operaciones.llamadas.anular).toHaveLength(0);
  });

  it('E7 · sin ANULAR → 403 SIN_FUNCIONALIDAD sin llamar, aunque el id no sea UUID', async () => {
    const { operaciones, anular } = await sesionDe(CARLA.rut);

    const conUuid = await anular(ID);
    const sinUuid = await anular('abc');

    for (const res of [conUuid, sinUuid]) {
      expect(res.status).toBe(403);
      expect(res.body.codigo).toBe('SIN_FUNCIONALIDAD');
    }
    expect(operaciones.llamadas.anular).toHaveLength(0);
  });

  it('E8 · un id que no es UUID → 404 OPERACION_NO_ENCONTRADA sin llamar al servicio', async () => {
    const { operaciones, anular } = await sesionDe(ANA.rut);

    const res = await anular('no-es-uuid');

    expect(res.status).toBe(404);
    expect(res.headers['content-type']).toContain('application/problem+json');
    expect(res.body.codigo).toBe('OPERACION_NO_ENCONTRADA');
    expect(operaciones.llamadas.anular).toHaveLength(0);
  });

  it('E1 · anula con el contexto de la sesión y responde la operación ANULADA; el cuerpo se ignora', async () => {
    const { operaciones, anular } = await sesionDe(ANA.rut);

    const res = await anular(ID, { motivo: 'x', empresaId: 'otra' });

    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ id: ID, estado: 'ANULADA', estadoCargo: 'SIN_CARGO' });
    expect(operaciones.llamadas.anular).toHaveLength(1);
    expect(operaciones.llamadas.anular[0]!.id).toBe(ID);
    expect(operaciones.llamadas.anular[0]!.contexto).toMatchObject({
      usuarioId: ANA.id,
      empresaId: 'e-1',
    });
  });

  it.each([
    [409, 'ESTADO_INVALIDO', 'La operación está Liberada y no se puede anular'],
    [404, 'OPERACION_NO_ENCONTRADA', 'La operación no existe'],
    [403, 'SIN_FUNCIONALIDAD', 'Sin la funcionalidad ANULAR'],
    [503, 'SERVICIO_NO_DISPONIBLE', 'Intente nuevamente más tarde'],
  ])('reenvía el %i %s del cliente con su detail', async (status, codigo, detail) => {
    const { anular } = await sesionDe(
      ANA.rut,
      new ProblemaHttp(problema(status, codigo, 'Título', detail)),
    );

    const res = await anular(ID);

    expect(res.status).toBe(status);
    expect(res.body).toMatchObject({ status, codigo, detail });
  });
});
