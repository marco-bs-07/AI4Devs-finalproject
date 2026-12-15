import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import type { AddressInfo } from 'node:net';
import jwt from 'jsonwebtoken';
import { crearOperacionesClient } from '../src/clients/operacionesClient';
import { ProblemaHttp } from '../src/domain/problema';
import type { RegistroOperacion } from '../src/domain/registro';
import { crearFirmadorJwtInterno } from '../src/seguridad/jwtInterno';
import { SECRETO_INTERNO, relojManual } from './soporte';

let srv: Server | undefined;
afterEach(() => new Promise<void>((r) => (srv ? srv.close(() => r()) : r())));

function servidor(manejar: (req: IncomingMessage, res: ServerResponse) => void): Promise<string> {
  return new Promise((resolve) => {
    srv = createServer(manejar);
    srv.listen(0, '127.0.0.1', () =>
      resolve(`http://127.0.0.1:${(srv!.address() as AddressInfo).port}`),
    );
  });
}

const { reloj } = relojManual();
const firmador = crearFirmadorJwtInterno(SECRETO_INTERNO, reloj);
const CTX = {
  usuarioId: 'a-1',
  rut: '12345678-5',
  empresaId: 'e-1',
  empresaRut: '76123456-0',
  tipo: 'DELEGADO',
  funcionalidades: ['REGISTRAR'],
};
const CUERPO: RegistroOperacion = {
  cuentaCargo: '0011223344',
  rutBeneficiario: '76543210-3',
  nombreBeneficiario: 'Servicios Andes SpA',
  bancoAbonoCodigo: '102',
  cuentaAbono: '987654321',
  monto: 120_000_000,
  fechaCurse: '2026-12-15',
  glosa: 'Pago proveedor',
};
const OPERACION = {
  id: 'op-1',
  numero: 1000,
  ...CUERPO,
  bancoAbonoNombre: 'Banco Cordillera',
  estado: 'REGISTRADA',
  estadoCargo: 'SIN_CARGO',
  creadoEn: '2026-12-14T10:15:30-03:00',
};
const cliente = (url: string, timeout = 1000) =>
  crearOperacionesClient(url, firmador, timeout, () => 'cid-12345678');

async function rechazo(p: Promise<unknown>): Promise<ProblemaHttp> {
  try {
    await p;
  } catch (e) {
    return e as ProblemaHttp;
  }
  throw new Error('se esperaba un error');
}

describe('operacionesClient (spec HU-03, T8)', () => {
  it('hace POST /operaciones con el JWT de usuario (con empresaRut), el correlation-id y el cuerpo', async () => {
    let claims: jwt.JwtPayload | undefined;
    let recibido: unknown;
    let metodo: string | undefined;
    let cid: string | undefined;
    const url = await servidor((req, res) => {
      metodo = `${req.method} ${req.url}`;
      cid = req.headers['x-correlation-id'] as string;
      claims = jwt.verify(req.headers.authorization!.replace('Bearer ', ''), SECRETO_INTERNO, {
        audience: 'tav-servicios',
        issuer: 'tav-bff',
        // Se verifica con el mismo reloj fijo que firmó; con la hora real el token "caduca" con el calendario.
        clockTimestamp: Math.floor(reloj().getTime() / 1000),
      }) as jwt.JwtPayload;
      let datos = '';
      req.on('data', (c) => (datos += c));
      req.on('end', () => {
        recibido = JSON.parse(datos);
        res.writeHead(201, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ ...OPERACION, interno: 'no se reenvía' }));
      });
    });

    const op = await cliente(url).registrar(CTX, CUERPO);

    expect(metodo).toBe('POST /operaciones');
    expect(cid).toBe('cid-12345678');
    expect(claims).toMatchObject({ sub: 'a-1', empresaId: 'e-1', empresaRut: '76123456-0' });
    expect(recibido).toEqual(CUERPO);
    expect(op).toEqual(OPERACION);
    expect(op).not.toHaveProperty('interno');
  });

  it.each([400, 403, 422])('reenvía el problema %i sin campos internos', async (status) => {
    const url = await servidor((_r, res) => {
      res.writeHead(status, { 'Content-Type': 'application/problem+json' });
      res.end(
        JSON.stringify({
          type: 'https://bancoaustral.cl/errores/x',
          title: 'T',
          status,
          codigo: 'CUENTA_NO_PERTENECE',
          instance: '/operaciones',
          errores: [{ campo: 'cuentaCargo', codigo: 'CUENTA_NO_PERTENECE', extra: 1 }],
        }),
      );
    });

    const e = await rechazo(cliente(url).registrar(CTX, CUERPO));

    expect(e).toBeInstanceOf(ProblemaHttp);
    expect(e.problema.status).toBe(status);
    expect(e.problema.codigo).toBe('CUENTA_NO_PERTENECE');
    expect(e.problema).not.toHaveProperty('instance');
    expect(e.problema.errores).toEqual([{ campo: 'cuentaCargo', codigo: 'CUENTA_NO_PERTENECE' }]);
  });

  it.each([
    [401, '{"codigo":"TOKEN_INTERNO_INVALIDO"}'],
    [500, '{"codigo":"ERROR_INTERNO"}'],
    [503, '{"codigo":"SERVICIO_NO_DISPONIBLE"}'],
    [422, 'no es json'],
    [201, '{"sin":"numero"}'],
    [200, JSON.stringify(OPERACION)],
  ])('HTTP %i con %s → 503', async (status, cuerpo) => {
    const url = await servidor((_r, res) => res.writeHead(status).end(cuerpo));

    const e = await rechazo(cliente(url).registrar(CTX, CUERPO));

    expect(e.problema.status).toBe(503);
    expect(e.problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });

  it('timeout → 503', async () => {
    const url = await servidor((_r, res) => setTimeout(() => res.writeHead(201).end('{}'), 300));
    const e = await rechazo(cliente(url, 50).registrar(CTX, CUERPO));
    expect(e.problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });

  it('servicio apagado → 503', async () => {
    const e = await rechazo(cliente('http://127.0.0.1:1').registrar(CTX, CUERPO));
    expect(e.problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });
});
