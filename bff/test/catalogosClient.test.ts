import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import type { AddressInfo } from 'node:net';
import jwt from 'jsonwebtoken';
import { crearCatalogosClient } from '../src/clients/catalogosClient';
import { ProblemaHttp } from '../src/domain/problema';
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
const cliente = (url: string, timeout = 1000) =>
  crearCatalogosClient(
    { feriados: url, bancos: url, cuentas: url },
    firmador,
    timeout,
    () => 'cid-12345678',
  );

describe('catalogosClient (T15, T18)', () => {
  it('envía el JWT de usuario (no el de servicio), la query y el correlation-id', async () => {
    let claims: jwt.JwtPayload | undefined;
    let ruta: string | undefined;
    let cid: string | undefined;
    const url = await servidor((req, res) => {
      claims = jwt.verify(req.headers.authorization!.replace('Bearer ', ''), SECRETO_INTERNO, {
        audience: 'tav-servicios',
        issuer: 'tav-bff',
        // Se verifica con el mismo reloj fijo que firmó; con la hora real el token "caduca" con el calendario.
        clockTimestamp: Math.floor(reloj().getTime() / 1000),
      }) as jwt.JwtPayload;
      ruta = req.url;
      cid = req.headers['x-correlation-id'] as string;
      res.writeHead(200).end('[]');
    });

    await cliente(url).feriados(CTX, '2026-09-01', '2026-09-30');

    expect(ruta).toBe('/feriados?desde=2026-09-01&hasta=2026-09-30');
    expect(claims?.sub).toBe('a-1');
    expect(claims?.sub).not.toBe('bff');
    expect(claims?.empresaId).toBe('e-1');
    expect(claims?.empresaRut).toBe('76123456-0');
    expect(cid).toBe('cid-12345678');
  });

  it('bancos usa el servicio pedido', async () => {
    let ruta: string | undefined;
    const url = await servidor((req, res) => {
      ruta = req.url;
      res.writeHead(200).end('[]');
    });

    await cliente(url).bancos(CTX, 'TEF');

    expect(ruta).toBe('/bancos?servicio=TEF');
  });

  it.each([400, 422])(
    'reenvía el %d con su código y errores[], sin campos internos',
    async (status) => {
      const url = await servidor((_r, res) =>
        res.writeHead(status).end(
          JSON.stringify({
            type: 'https://interno',
            title: 'Solicitud inválida',
            status,
            detail: 'Revise',
            instance: '/feriados',
            codigo: 'SOLICITUD_INVALIDA',
            errores: [{ campo: 'hasta', codigo: 'RANGO_INVALIDO', extra: 'x' }],
            interno: 'no debe salir',
          }),
        ),
      );

      const error = await cliente(url)
        .feriados(CTX, '2026-01-01', '2026-01-02')
        .catch((e) => e);

      expect(error.problema).toEqual({
        type: 'https://bancoaustral.cl/errores/solicitud-invalida',
        title: 'Solicitud inválida',
        status,
        detail: 'Revise',
        codigo: 'SOLICITUD_INVALIDA',
        errores: [{ campo: 'hasta', codigo: 'RANGO_INVALIDO' }],
      });
    },
  );

  it('un 200 que no es JSON → 503', async () => {
    const url = await servidor((_r, res) => res.writeHead(200).end('<html>proxy</html>'));

    const error = await cliente(url)
      .bancos(CTX, 'LBTR')
      .catch((e) => e);

    expect(error.problema).toMatchObject({ status: 503, codigo: 'SERVICIO_NO_DISPONIBLE' });
  });

  it.each([
    [401, '{"codigo":"TOKEN_INTERNO_INVALIDO"}'],
    [403, '{"codigo":"ACCESO_DENEGADO"}'],
    [500, '{}'],
    [400, 'no es json'],
  ])('%d (%s) → 503, nunca reenviado', async (status, cuerpo) => {
    const url = await servidor((_r, res) => res.writeHead(status).end(cuerpo));

    const error = await cliente(url)
      .bancos(CTX, 'LBTR')
      .catch((e) => e);

    expect(error).toBeInstanceOf(ProblemaHttp);
    expect(error.problema).toMatchObject({ status: 503, codigo: 'SERVICIO_NO_DISPONIBLE' });
    expect(error.causa).toContain('ms-bancos');
  });

  it('timeout → 503', async () => {
    const url = await servidor((_r, res) => setTimeout(() => res.writeHead(200).end('[]'), 300));

    const error = await cliente(url, 50)
      .feriados(CTX, '2026-01-01', '2026-01-02')
      .catch((e) => e);

    expect(error.problema.status).toBe(503);
  });
});

describe('catalogosClient · cuentas (T15 de HU-12a)', () => {
  it('consulta sim-core-cuentas con el RUT codificado y el JWT de usuario', async () => {
    let ruta: string | undefined;
    let sub: string | undefined;
    const url = await servidor((req, res) => {
      ruta = req.url;
      sub = (jwt.decode(req.headers.authorization!.replace('Bearer ', '')) as jwt.JwtPayload).sub;
      res
        .writeHead(200, { 'Content-Type': 'application/json' })
        .end('[{"numero":"0011223344","moneda":"CLP","saldo":999999999999999,"estado":"ACTIVA"}]');
    });

    const cuentas = await cliente(url).cuentas(CTX, '76123456-0');

    expect(ruta).toBe('/cuentas?rutTitular=76123456-0');
    expect(sub).toBe('a-1');
    expect(cuentas[0]!.saldo).toBe(999_999_999_999_999);
  });

  it.each([
    [
      400,
      '{"status":400,"codigo":"SOLICITUD_INVALIDA","errores":[{"campo":"rutTitular","codigo":"VALOR_INVALIDO"}]}',
    ],
    [404, '{"status":404,"codigo":"RECURSO_NO_ENCONTRADO"}'],
    [422, '{"status":422,"codigo":"ALGO"}'],
    [401, '{"status":401,"codigo":"TOKEN_INTERNO_INVALIDO"}'],
    [500, '{"status":500,"codigo":"ERROR_INTERNO"}'],
  ])('un %i del core nunca se reenvía: 503', async (status, cuerpo) => {
    const url = await servidor((_req, res) =>
      res.writeHead(status, { 'Content-Type': 'application/problem+json' }).end(cuerpo),
    );

    const error = await cliente(url)
      .cuentas(CTX, '76123456-0')
      .catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ProblemaHttp);
    expect((error as ProblemaHttp).problema.status).toBe(503);
    expect((error as ProblemaHttp).problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });

  it('timeout: 503', async () => {
    const lento = await servidor(() => undefined);
    const error = await cliente(lento, 50)
      .cuentas(CTX, '76123456-0')
      .catch((e: unknown) => e);
    expect((error as ProblemaHttp).problema.status).toBe(503);
  });

  it.each([
    ['no es JSON', 'hola'],
    ['un objeto', '{}'],
    ['null', 'null'],
  ])('un 200 cuyo cuerpo es %s: 503 (no un 500 al mapear)', async (_caso, cuerpo) => {
    const url = await servidor((_req, res) =>
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(cuerpo),
    );

    const error = await cliente(url)
      .cuentas(CTX, '76123456-0')
      .catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ProblemaHttp);
    expect((error as ProblemaHttp).problema.status).toBe(503);
  });
});
