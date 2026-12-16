import { createServer, type IncomingMessage, type Server, type ServerResponse } from 'node:http';
import type { AddressInfo } from 'node:net';
import jwt from 'jsonwebtoken';
import { crearUsuariosClient } from '../src/clients/usuariosClient';
import { ProblemaHttp } from '../src/domain/problema';
import { crearFirmadorJwtInterno } from '../src/seguridad/jwtInterno';
import { ANA, SECRETO_INTERNO, relojManual } from './soporte';

type Manejador = (req: IncomingMessage, cuerpo: string, res: ServerResponse) => void;

let srv: Server | undefined;
afterEach(() => new Promise<void>((r) => (srv ? srv.close(() => r()) : r())));

function servidor(manejar: Manejador): Promise<string> {
  return new Promise((resolve) => {
    srv = createServer((req, res) => {
      let cuerpo = '';
      req.on('data', (c) => (cuerpo += c));
      req.on('end', () => manejar(req, cuerpo, res));
    });
    srv.listen(0, '127.0.0.1', () =>
      resolve(`http://127.0.0.1:${(srv!.address() as AddressInfo).port}`),
    );
  });
}

const { reloj } = relojManual(new Date());
const firmador = crearFirmadorJwtInterno(SECRETO_INTERNO, reloj);
const verificar = (auth: string | undefined) =>
  jwt.verify(auth!.replace('Bearer ', ''), SECRETO_INTERNO, {
    algorithms: ['HS256'],
    issuer: 'tav-bff',
    audience: 'tav-servicios',
  }) as jwt.JwtPayload;

describe('usuariosClient', () => {
  it('autenticar envía un token de servicio y el body con RUT y contraseña', async () => {
    let claims: jwt.JwtPayload | undefined;
    let body: unknown;
    const url = await servidor((req, cuerpo, res) => {
      claims = verificar(req.headers.authorization);
      body = JSON.parse(cuerpo);
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(ANA));
    });

    const usuario = await crearUsuariosClient(url, firmador, 1000).autenticar('12345678-5', 'x');

    expect(usuario).toEqual(ANA);
    expect(claims?.sub).toBe('bff');
    expect(claims?.rut).toBeUndefined();
    expect(claims!.exp! - claims!.iat!).toBe(60);
    expect(body).toEqual({ rut: '12345678-5', password: 'x' });
  });

  it('empresas envía un token de usuario con su id y RUT', async () => {
    let claims: jwt.JwtPayload | undefined;
    let ruta: string | undefined;
    const url = await servidor((req, _c, res) => {
      claims = verificar(req.headers.authorization);
      ruta = req.url;
      res.writeHead(200).end('[]');
    });

    await crearUsuariosClient(url, firmador, 1000).empresas(ANA);

    expect(ruta).toBe('/usuarios/a-1/empresas');
    expect(claims?.sub).toBe('a-1');
    expect(claims?.rut).toBe('12345678-5');
  });

  it('401 CREDENCIALES_INVALIDAS de ms-usuarios → null', async () => {
    const url = await servidor((_r, _c, res) =>
      res.writeHead(401).end(JSON.stringify({ status: 401, codigo: 'CREDENCIALES_INVALIDAS' })),
    );
    await expect(
      crearUsuariosClient(url, firmador, 1000).autenticar('1-9', 'x'),
    ).resolves.toBeNull();
  });

  it.each([
    ['TOKEN_INTERNO_INVALIDO (secretos distintos)', { codigo: 'TOKEN_INTERNO_INVALIDO' }],
    ['sin código', {}],
  ])('otro 401 de ms-usuarios (%s) → 503, nunca "clave incorrecta"', async (_c, cuerpo) => {
    const url = await servidor((_r, _c2, res) => res.writeHead(401).end(JSON.stringify(cuerpo)));
    const error = await crearUsuariosClient(url, firmador, 1000)
      .autenticar('1-9', 'x')
      .catch((e) => e);
    expect(error).toBeInstanceOf(ProblemaHttp);
    expect(error.problema).toMatchObject({ status: 503, codigo: 'SERVICIO_NO_DISPONIBLE' });
    expect(error.causa).toContain('401');
  });

  it('propaga el X-Correlation-Id de la petición en curso', async () => {
    let recibido: string | undefined;
    const url = await servidor((req, _c, res) => {
      recibido = req.headers['x-correlation-id'] as string;
      res.writeHead(200).end(JSON.stringify(ANA));
    });

    await crearUsuariosClient(url, firmador, 1000, () => 'abc12345-correlacion').autenticar(
      '1-9',
      'x',
    );

    expect(recibido).toBe('abc12345-correlacion');
  });

  it('400 con problema RFC 7807 se reenvía con su código (sin campos internos)', async () => {
    const url = await servidor((_r, _c, res) =>
      res
        .writeHead(400)
        .end(JSON.stringify({ status: 400, codigo: 'SOLICITUD_INVALIDA', title: 'x', type: 't' })),
    );
    await expect(
      crearUsuariosClient(url, firmador, 1000).autenticar('1-9', 'x'),
    ).rejects.toMatchObject({
      problema: { status: 400, codigo: 'SOLICITUD_INVALIDA' },
    });
  });

  it.each([
    ['500', (res: ServerResponse) => res.writeHead(500).end('{}')],
    ['403', (res: ServerResponse) => res.writeHead(403).end('{}')],
  ])('%s → 503 SERVICIO_NO_DISPONIBLE', async (_c, responder) => {
    const url = await servidor((_r, _b, res) => responder(res));
    const error = await crearUsuariosClient(url, firmador, 1000)
      .empresas(ANA)
      .catch((e) => e);
    expect(error).toBeInstanceOf(ProblemaHttp);
    expect(error.problema).toMatchObject({ status: 503, codigo: 'SERVICIO_NO_DISPONIBLE' });
  });

  it('timeout → 503', async () => {
    const url = await servidor((_r, _c, res) =>
      setTimeout(() => res.writeHead(200).end('[]'), 400),
    );
    const error = await crearUsuariosClient(url, firmador, 100)
      .empresas(ANA)
      .catch((e) => e);
    expect(error.problema.status).toBe(503);
    srv?.closeAllConnections();
  });

  it('servicio caído → 503', async () => {
    const error = await crearUsuariosClient('http://127.0.0.1:1', firmador, 500)
      .autenticar('1-9', 'x')
      .catch((e) => e);
    expect(error.problema.status).toBe(503);
  });

  describe('totpActual (HU-10)', () => {
    const CONTEXTO = {
      usuarioId: 'a-3',
      rut: '15975346-8',
      empresaId: 'e-1',
      empresaRut: '76123456-0',
      tipo: 'APODERADO',
      funcionalidades: ['FIRMAR'],
    };

    it('envía el JWT del usuario con tipo y empresa, y devuelve solo codigo y segundos', async () => {
      let claims: jwt.JwtPayload | undefined;
      let ruta: string | undefined;
      const url = await servidor((req, _c, res) => {
        claims = verificar(req.headers.authorization);
        ruta = req.url;
        res
          .writeHead(200, { 'Content-Type': 'application/json' })
          .end(JSON.stringify({ codigo: '005924', segundosRestantes: 30, extra: 'x' }));
      });

      const totp = await crearUsuariosClient(url, firmador, 1000).totpActual(CONTEXTO);

      expect(totp).toEqual({ codigo: '005924', segundosRestantes: 30 });
      expect(ruta).toBe('/usuarios/a-3/totp/actual');
      expect(claims).toMatchObject({ sub: 'a-3', tipo: 'APODERADO', empresaId: 'e-1' });
    });

    it('404 RECURSO_NO_ENCONTRADO (sin perfil demo) → 404 TOKEN_VIRTUAL_NO_DISPONIBLE', async () => {
      const url = await servidor((_r, _c, res) =>
        res.writeHead(404).end(JSON.stringify({ status: 404, codigo: 'RECURSO_NO_ENCONTRADO' })),
      );
      const error = await crearUsuariosClient(url, firmador, 1000)
        .totpActual(CONTEXTO)
        .catch((e) => e);
      expect(error.problema).toMatchObject({ status: 404, codigo: 'TOKEN_VIRTUAL_NO_DISPONIBLE' });
    });

    it.each([
      ['otro 404', 404, { codigo: 'OTRO' }],
      ['404 sin cuerpo', 404, null],
      ['409 TOTP_NO_CONFIGURADO', 409, { codigo: 'TOTP_NO_CONFIGURADO' }],
      ['400', 400, { status: 400, codigo: 'SOLICITUD_INVALIDA' }],
      ['403', 403, { codigo: 'ACCESO_DENEGADO' }],
      ['500', 500, {}],
      ['200 con codigo numérico', 200, { codigo: 81804, segundosRestantes: 10 }],
      ['200 con 5 dígitos', 200, { codigo: '81804', segundosRestantes: 10 }],
      ['200 con segundos fuera de rango', 200, { codigo: '081804', segundosRestantes: 31 }],
      ['200 con cuerpo no JSON', 200, 'no-json'],
    ])('%s → 503 sin el cuerpo en la causa', async (_n, status, cuerpo) => {
      const url = await servidor((_r, _c, res) =>
        res.writeHead(status).end(typeof cuerpo === 'string' ? cuerpo : JSON.stringify(cuerpo)),
      );
      const error = await crearUsuariosClient(url, firmador, 1000)
        .totpActual(CONTEXTO)
        .catch((e) => e);
      expect(error).toBeInstanceOf(ProblemaHttp);
      expect(error.problema).toMatchObject({ status: 503, codigo: 'SERVICIO_NO_DISPONIBLE' });
      expect(error.causa).not.toContain('81804');
    });

    it('timeout → 503', async () => {
      const url = await servidor((_r, _c, res) =>
        setTimeout(() => res.writeHead(200).end('{}'), 400),
      );
      const error = await crearUsuariosClient(url, firmador, 100)
        .totpActual(CONTEXTO)
        .catch((e) => e);
      expect(error.problema.status).toBe(503);
      srv?.closeAllConnections();
    });
  });

  describe('validarTotp (HU-04)', () => {
    const CONTEXTO = {
      usuarioId: 'a-3',
      rut: '15975346-8',
      empresaId: 'e-1',
      empresaRut: '76123456-0',
      tipo: 'APODERADO',
      funcionalidades: ['FIRMAR'],
    };

    it('hace POST /usuarios/{id}/totp/validar con el JWT del usuario y el código como texto', async () => {
      let claims: jwt.JwtPayload | undefined;
      let ruta: string | undefined;
      let metodo: string | undefined;
      let body: unknown;
      const url = await servidor((req, cuerpo, res) => {
        claims = verificar(req.headers.authorization);
        ruta = req.url;
        metodo = req.method;
        body = JSON.parse(cuerpo);
        res.writeHead(200, { 'Content-Type': 'application/json' }).end('{"valido":true}');
      });

      const valido = await crearUsuariosClient(url, firmador, 1000).validarTotp(CONTEXTO, '012345');

      expect(valido).toBe(true);
      expect(metodo).toBe('POST');
      expect(ruta).toBe('/usuarios/a-3/totp/validar');
      expect(body).toEqual({ codigo: '012345' });
      expect(claims).toMatchObject({ sub: 'a-3', tipo: 'APODERADO' });
    });

    it('{valido: false} → false', async () => {
      const url = await servidor((_r, _c, res) =>
        res.writeHead(200, { 'Content-Type': 'application/json' }).end('{"valido":false}'),
      );

      expect(await crearUsuariosClient(url, firmador, 1000).validarTotp(CONTEXTO, '111111')).toBe(
        false,
      );
    });

    it.each([
      ['200 sin valido', 200, '{}'],
      ['200 con valido no booleano', 200, '{"valido":"true"}'],
      ['200 no JSON', 200, 'ok'],
      ['400', 400, '{"status":400,"codigo":"SOLICITUD_INVALIDA"}'],
      ['403', 403, '{"status":403,"codigo":"ACCESO_DENEGADO"}'],
      ['500', 500, ''],
    ])('%s → 503 SERVICIO_NO_DISPONIBLE, sin el código en la causa', async (_n, status, cuerpo) => {
      const url = await servidor((_r, _c, res) =>
        res.writeHead(status, { 'Content-Type': 'application/json' }).end(cuerpo),
      );

      const error = await crearUsuariosClient(url, firmador, 1000)
        .validarTotp(CONTEXTO, '987654')
        .catch((e: unknown) => e);

      expect(error).toBeInstanceOf(ProblemaHttp);
      expect((error as ProblemaHttp).problema.status).toBe(503);
      expect((error as ProblemaHttp).causa).not.toContain('987654');
    });

    it('timeout → 503', async () => {
      const url = await servidor(() => undefined);

      const error = await crearUsuariosClient(url, firmador, 50)
        .validarTotp(CONTEXTO, '123456')
        .catch((e: unknown) => e);

      expect((error as ProblemaHttp).problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
    });
  });

  describe('usuariosDeEmpresa (spec HU-06, D2)', () => {
    const CONTEXTO = {
      usuarioId: 'a-1',
      rut: '12345678-5',
      empresaId: 'e0000000-0000-4000-8000-000000000001',
      empresaRut: '76123456-0',
      tipo: 'DELEGADO',
      funcionalidades: ['CONSULTAR'],
    };

    it('hace GET /empresas/{empresaActiva}/usuarios con el JWT del usuario y deja solo id, rut y nombre', async () => {
      let claims: jwt.JwtPayload | undefined;
      let ruta: string | undefined;
      const url = await servidor((req, _c, res) => {
        claims = verificar(req.headers.authorization);
        ruta = req.url;
        res
          .writeHead(200, { 'Content-Type': 'application/json' })
          .end(
            JSON.stringify([
              { id: 'a-1', rut: '12345678-5', nombre: 'Ana Delegada', email: 'x@y', activo: true },
            ]),
          );
      });

      const usuarios = await crearUsuariosClient(url, firmador, 1000).usuariosDeEmpresa(CONTEXTO);

      expect(ruta).toBe('/empresas/e0000000-0000-4000-8000-000000000001/usuarios');
      expect(claims?.sub).toBe('a-1');
      expect(claims?.empresaId).toBe(CONTEXTO.empresaId);
      expect(claims?.funcionalidades).toEqual(['CONSULTAR']);
      expect(usuarios).toEqual([{ id: 'a-1', rut: '12345678-5', nombre: 'Ana Delegada' }]);
    });

    it.each([
      ['403', 403, '{"status":403,"codigo":"ACCESO_DENEGADO"}'],
      ['500', 500, ''],
      ['200 que no es lista', 200, '{"id":"a-1"}'],
      ['200 con un usuario sin nombre', 200, '[{"id":"a-1","rut":"1-9"}]'],
    ])('%s → 503 SERVICIO_NO_DISPONIBLE', async (_n, status, cuerpo) => {
      const url = await servidor((_r, _c, res) =>
        res.writeHead(status, { 'Content-Type': 'application/json' }).end(cuerpo),
      );

      const error = await crearUsuariosClient(url, firmador, 1000)
        .usuariosDeEmpresa(CONTEXTO)
        .catch((e: unknown) => e);

      expect((error as ProblemaHttp).problema.status).toBe(503);
    });

    it('timeout → 503', async () => {
      const url = await servidor(() => undefined);

      const error = await crearUsuariosClient(url, firmador, 50)
        .usuariosDeEmpresa(CONTEXTO)
        .catch((e: unknown) => e);

      expect((error as ProblemaHttp).problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
    });
  });
});
