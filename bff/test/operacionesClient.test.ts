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

describe('operacionesClient · firma y bandeja (spec HU-04, T13)', () => {
  const CTX_FIRMA = { ...CTX, tipo: 'APODERADO', funcionalidades: ['FIRMAR'] };
  const ID = '0f000000-0000-4000-8000-000000000003';
  const LOTE = {
    resumen: { total: 1, exitosas: 0, rechazadas: 1, interno: 'x' },
    resultados: [
      {
        operacionId: ID,
        numero: 1002,
        resultado: 'RECHAZADA',
        estado: 'REGISTRADA',
        grupo: null,
        codigoError: 'SIN_PODERES',
        mensaje: 'No tiene poderes sobre la cuenta cargo',
        version: 3,
      },
    ],
  };

  it('firmar hace POST /operaciones/firmas solo con los IDs y devuelve solo los campos del contrato', async () => {
    let ruta: string | undefined;
    let body = '';
    let claims: jwt.JwtPayload | undefined;
    let cid: string | undefined;
    const url = await servidor((req, res) => {
      ruta = `${req.method} ${req.url}`;
      cid = req.headers['x-correlation-id'] as string;
      claims = jwt.decode(req.headers.authorization!.replace('Bearer ', '')) as jwt.JwtPayload;
      req.on('data', (c) => (body += c));
      req.on('end', () =>
        res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(LOTE)),
      );
    });

    const r = await crearOperacionesClient(url, firmador, 1000, () => 'cid-1').firmar(CTX_FIRMA, [
      ID,
    ]);

    expect(ruta).toBe('POST /operaciones/firmas');
    expect(JSON.parse(body)).toEqual({ operacionIds: [ID] });
    expect(cid).toBe('cid-1');
    expect(claims).toMatchObject({ sub: 'a-1', tipo: 'APODERADO', funcionalidades: ['FIRMAR'] });
    expect(r).toEqual({
      resumen: { total: 1, exitosas: 0, rechazadas: 1 },
      resultados: [
        {
          operacionId: ID,
          numero: 1002,
          resultado: 'RECHAZADA',
          estado: 'REGISTRADA',
          grupo: null,
          codigoError: 'SIN_PODERES',
          mensaje: 'No tiene poderes sobre la cuenta cargo',
        },
      ],
    });
  });

  it('bandejaFirma hace GET /operaciones/bandeja-firma y devuelve solo los campos del contrato', async () => {
    let ruta: string | undefined;
    const fila = {
      id: ID,
      numero: 1002,
      cuentaCargo: '0011223344',
      nombreBeneficiario: 'Servicios Andes SpA',
      bancoAbonoNombre: 'Banco Cordillera',
      monto: 120_000_000,
      fechaCurse: '2026-12-15',
      estado: 'REGISTRADA',
    };
    const url = await servidor((req, res) => {
      ruta = `${req.method} ${req.url}`;
      res
        .writeHead(200, { 'Content-Type': 'application/json' })
        .end(JSON.stringify([{ ...fila, empresaId: 'e-1' }]));
    });

    const r = await crearOperacionesClient(url, firmador, 1000).bandejaFirma(CTX_FIRMA);

    expect(ruta).toBe('GET /operaciones/bandeja-firma');
    expect(r).toEqual([fila]);
  });

  it('400 LOTE_INVALIDO y 403 SIN_FUNCIONALIDAD del servicio se reenvían', async () => {
    for (const [status, codigo] of [
      [400, 'LOTE_INVALIDO'],
      [403, 'SIN_FUNCIONALIDAD'],
    ] as const) {
      const url = await servidor((_req, res) =>
        res
          .writeHead(status, { 'Content-Type': 'application/problem+json' })
          .end(JSON.stringify({ status, codigo, title: 't', instance: '/operaciones/firmas' })),
      );
      const error = await crearOperacionesClient(url, firmador, 1000)
        .firmar(CTX_FIRMA, [ID])
        .catch((e: unknown) => e);
      expect((error as ProblemaHttp).problema).toMatchObject({ status, codigo });
      expect((error as ProblemaHttp).problema).not.toHaveProperty('instance');
      await new Promise<void>((r) => srv!.close(() => r()));
      srv = undefined;
    }
  });

  it.each([
    ['500', 500, '{}'],
    ['401 del servicio', 401, '{"codigo":"TOKEN_INTERNO_INVALIDO"}'],
    ['200 sin resultados', 200, '{"resumen":{}}'],
    [
      '200 con un resultado desconocido',
      200,
      JSON.stringify({ resumen: {}, resultados: [{ operacionId: 'x', resultado: 'OK' }] }),
    ],
    ['200 no JSON', 200, 'no'],
  ])('firmar: %s → 503', async (_n, status, cuerpo) => {
    const url = await servidor((_req, res) =>
      res.writeHead(status, { 'Content-Type': 'application/json' }).end(cuerpo),
    );

    const error = await crearOperacionesClient(url, firmador, 1000)
      .firmar(CTX_FIRMA, [ID])
      .catch((e: unknown) => e);

    expect((error as ProblemaHttp).problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });

  it('bandejaFirma: cuerpo que no es lista o timeout → 503', async () => {
    let url = await servidor((_req, res) =>
      res.writeHead(200, { 'Content-Type': 'application/json' }).end('{"id":"x"}'),
    );
    let error = await crearOperacionesClient(url, firmador, 1000)
      .bandejaFirma(CTX_FIRMA)
      .catch((e: unknown) => e);
    expect((error as ProblemaHttp).problema.status).toBe(503);
    await new Promise<void>((r) => srv!.close(() => r()));

    url = await servidor(() => undefined);
    error = await crearOperacionesClient(url, firmador, 50)
      .bandejaFirma(CTX_FIRMA)
      .catch((e: unknown) => e);
    expect((error as ProblemaHttp).problema.status).toBe(503);
  });
});

describe('operacionesClient: liberación (spec HU-05, T15)', () => {
  const ID = '0e000000-0000-4000-8000-000000000001';
  const CTX_LIBERAR = { ...CTX, tipo: 'DELEGADO', funcionalidades: ['LIBERAR'] };
  const RESULTADO = {
    operacionId: ID,
    numero: 1010,
    resultado: 'RECHAZADA',
    estado: 'RECHAZADA',
    estadoCargo: 'RECHAZADO',
    fechaCurse: '2026-12-14',
    codigoError: 'SALDO_INSUFICIENTE',
    mensaje: 'Saldo insuficiente en la cuenta cargo',
  };
  const BANDEJA = {
    corteHorario: true,
    saldos: [{ cuenta: '0011223344', saldo: 2_000_000_000, bloqueada: false }],
    operaciones: [
      {
        id: ID,
        numero: 1010,
        cuentaCargo: '0011223344',
        nombreBeneficiario: 'Transportes Biobío SpA',
        bancoAbonoNombre: 'Banco Valle Central',
        monto: 30_000_000,
        fechaCurse: '2026-12-14',
        liberableAhora: false,
      },
    ],
  };

  const cerrar = () => new Promise<void>((r) => srv!.close(() => r()));

  it('liberar hace POST /operaciones/liberaciones solo con los IDs y devuelve solo los campos del contrato', async () => {
    let ruta: string | undefined;
    let body = '';
    let claims: jwt.JwtPayload | undefined;
    let cid: string | undefined;
    const url = await servidor((req, res) => {
      ruta = `${req.method} ${req.url}`;
      cid = req.headers['x-correlation-id'] as string;
      claims = jwt.decode(req.headers.authorization!.replace('Bearer ', '')) as jwt.JwtPayload;
      req.on('data', (c) => (body += c));
      req.on('end', () =>
        res.writeHead(200, { 'Content-Type': 'application/json' }).end(
          JSON.stringify({
            resumen: { total: 1, exitosas: 0, rechazadas: 1, extra: 1 },
            resultados: [{ ...RESULTADO, empresaId: 'e-1', version: 3 }],
          }),
        ),
      );
    });

    const r = await crearOperacionesClient(url, firmador, 1000, () => 'cid-9').liberar(
      CTX_LIBERAR,
      [ID],
    );

    expect(ruta).toBe('POST /operaciones/liberaciones');
    expect(JSON.parse(body)).toEqual({ operacionIds: [ID] });
    expect(cid).toBe('cid-9');
    expect(claims).toMatchObject({ sub: 'a-1', tipo: 'DELEGADO', funcionalidades: ['LIBERAR'] });
    expect(r).toEqual({
      resumen: { total: 1, exitosas: 0, rechazadas: 1 },
      resultados: [RESULTADO],
    });
  });

  it('liberar usa su propio timeout, más largo que el del resto de ms-operaciones', async () => {
    // Responde a los 150 ms: el timeout general (50 ms) cortaría, el de la liberación (1 s) no
    const url = await servidor((_req, res) => {
      setTimeout(
        () =>
          res
            .writeHead(200, { 'Content-Type': 'application/json' })
            .end(
              JSON.stringify({ resumen: { total: 1, exitosas: 1, rechazadas: 0 }, resultados: [] }),
            ),
        150,
      );
    });
    const cliente = crearOperacionesClient(url, firmador, 50, () => undefined, 1000);

    await expect(cliente.liberar(CTX_LIBERAR, [ID])).resolves.toMatchObject({
      resumen: { total: 1 },
    });
    const error = await cliente.bandejaLiberacion(CTX_LIBERAR).catch((e: unknown) => e);
    expect((error as ProblemaHttp).problema.status).toBe(503);

    const corto = await crearOperacionesClient(url, firmador, 1000, () => undefined, 50)
      .liberar(CTX_LIBERAR, [ID])
      .catch((e: unknown) => e);
    expect((corto as ProblemaHttp).problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });

  it.each([
    ['500', 500, '{}'],
    ['401 del servicio', 401, '{"codigo":"TOKEN_INTERNO_INVALIDO"}'],
    ['200 sin resultados', 200, '{"resumen":{}}'],
    [
      '200 con un resultado de firma',
      200,
      JSON.stringify({
        resumen: {},
        resultados: [{ operacionId: 'x', resultado: 'FIRMA_COMPLETA' }],
      }),
    ],
    ['200 no JSON', 200, 'no'],
  ])('liberar: %s → 503', async (_n, status, cuerpo) => {
    const url = await servidor((_req, res) =>
      res.writeHead(status, { 'Content-Type': 'application/json' }).end(cuerpo),
    );

    const error = await crearOperacionesClient(url, firmador, 1000)
      .liberar(CTX_LIBERAR, [ID])
      .catch((e: unknown) => e);

    expect((error as ProblemaHttp).problema.codigo).toBe('SERVICIO_NO_DISPONIBLE');
  });

  it('liberar reenvía 400 LOTE_INVALIDO y 403 SIN_FUNCIONALIDAD sin campos internos', async () => {
    for (const [status, codigo] of [
      [400, 'LOTE_INVALIDO'],
      [403, 'SIN_FUNCIONALIDAD'],
    ] as const) {
      const url = await servidor((_req, res) =>
        res
          .writeHead(status, { 'Content-Type': 'application/problem+json' })
          .end(
            JSON.stringify({ status, codigo, title: 't', instance: '/operaciones/liberaciones' }),
          ),
      );
      const error = await crearOperacionesClient(url, firmador, 1000)
        .liberar(CTX_LIBERAR, [ID])
        .catch((e: unknown) => e);
      expect((error as ProblemaHttp).problema).toMatchObject({ status, codigo });
      expect((error as ProblemaHttp).problema).not.toHaveProperty('instance');
      await cerrar();
      srv = undefined;
    }
  });

  it('bandejaLiberacion hace GET /operaciones/bandeja-liberacion y devuelve solo los campos del contrato', async () => {
    let ruta: string | undefined;
    const url = await servidor((req, res) => {
      ruta = `${req.method} ${req.url}`;
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(
        JSON.stringify({
          ...BANDEJA,
          interno: 'x',
          saldos: [{ ...BANDEJA.saldos[0], moneda: 'CLP' }],
          operaciones: [{ ...BANDEJA.operaciones[0], empresaId: 'e-1', version: 1 }],
        }),
      );
    });

    const r = await crearOperacionesClient(url, firmador, 1000).bandejaLiberacion(CTX_LIBERAR);

    expect(ruta).toBe('GET /operaciones/bandeja-liberacion');
    expect(r).toEqual(BANDEJA);
  });

  it('bandejaLiberacion con saldos null (core caído) los deja en null', async () => {
    const url = await servidor((_req, res) =>
      res
        .writeHead(200, { 'Content-Type': 'application/json' })
        .end(JSON.stringify({ ...BANDEJA, saldos: null })),
    );

    const r = await crearOperacionesClient(url, firmador, 1000).bandejaLiberacion(CTX_LIBERAR);

    expect(r.saldos).toBeNull();
    expect(r.operaciones).toHaveLength(1);
  });

  it.each([
    ['una lista', '[]'],
    ['sin corteHorario', JSON.stringify({ ...BANDEJA, corteHorario: undefined })],
    ['sin saldos', JSON.stringify({ ...BANDEJA, saldos: undefined })],
    [
      'saldo no numérico',
      JSON.stringify({ ...BANDEJA, saldos: [{ cuenta: '1', saldo: '1', bloqueada: false }] }),
    ],
    ['fila sin liberableAhora', JSON.stringify({ ...BANDEJA, operaciones: [{ id: ID }] })],
    ['operaciones no lista', JSON.stringify({ ...BANDEJA, operaciones: {} })],
  ])('bandejaLiberacion: %s → 503', async (_n, cuerpo) => {
    const url = await servidor((_req, res) =>
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(cuerpo),
    );

    const error = await crearOperacionesClient(url, firmador, 1000)
      .bandejaLiberacion(CTX_LIBERAR)
      .catch((e: unknown) => e);

    expect((error as ProblemaHttp).problema.status).toBe(503);
  });
});

describe('operacionesClient: consulta (spec HU-06)', () => {
  const RESUMEN = {
    id: '0e000000-0000-4000-8000-000000000001',
    numero: 1010,
    cuentaCargo: '0011223344',
    nombreBeneficiario: 'Servicios Andes SpA',
    bancoAbonoNombre: 'Banco Cordillera',
    monto: 120000000,
    fechaCurse: '2026-12-14',
    estado: 'FIRMADA',
    estadoCargo: 'SIN_CARGO',
  };
  const DETALLE = {
    ...OPERACION,
    id: '0e000000-0000-4000-8000-000000000001',
    grupoFirmaCompleta: 'Directorio',
    motivoRechazo: null,
    usuarioRegistroId: 'a-1',
    usuarioLiberacionId: null,
    liberadaEn: null,
    version: 2,
    firmas: [
      {
        usuarioId: 'a-3',
        rutFirmante: '15975346-8',
        resultado: 'COMPLETA',
        grupoCompletado: 'Directorio',
        firmadoEn: '2026-12-14T09:02:00-03:00',
        interno: 'x',
      },
    ],
    historial: [
      {
        estadoAnterior: null,
        estadoNuevo: 'REGISTRADA',
        evento: 'REGISTRO',
        usuarioId: 'a-1',
        detalle: null,
        ocurridoEn: '2026-12-14T09:00:00-03:00',
        id: 'interno',
      },
    ],
  };

  it('listar hace GET /operaciones solo con los parámetros recibidos y devuelve los campos del contrato', async () => {
    let ruta: string | undefined;
    const url = await servidor((req, res) => {
      ruta = req.url;
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(
        JSON.stringify({
          contenido: [{ ...RESUMEN, version: 3 }],
          pagina: 1,
          tamano: 10,
          totalElementos: 11,
          totalPaginas: 2,
        }),
      );
    });

    const p = await cliente(url).listar(CTX, { estado: 'FIRMADA', pagina: '1', tamano: '10' });

    expect(ruta).toBe('/operaciones?estado=FIRMADA&pagina=1&tamano=10');
    expect(p).toEqual({
      contenido: [RESUMEN],
      pagina: 1,
      tamano: 10,
      totalElementos: 11,
      totalPaginas: 2,
    });
  });

  it('listar sin filtros no agrega query', async () => {
    let ruta: string | undefined;
    const url = await servidor((req, res) => {
      ruta = req.url;
      res
        .writeHead(200, { 'Content-Type': 'application/json' })
        .end('{"contenido":[],"pagina":0,"tamano":20,"totalElementos":0,"totalPaginas":0}');
    });

    await cliente(url).listar(CTX, {});

    expect(ruta).toBe('/operaciones');
  });

  it('listar reenvía 400 y 403; un cuerpo fuera del contrato es 503', async () => {
    const respuestas = [
      [
        400,
        '{"status":400,"codigo":"SOLICITUD_INVALIDA","errores":[{"campo":"hasta","codigo":"RANGO_INVALIDO"}]}',
      ],
      [403, '{"status":403,"codigo":"SIN_FUNCIONALIDAD"}'],
      [200, '{"contenido":"no"}'],
    ] as const;
    const codigos: (string | number)[] = [];
    for (const [status, cuerpo] of respuestas) {
      const url = await servidor((_req, res) =>
        res.writeHead(status, { 'Content-Type': 'application/json' }).end(cuerpo),
      );
      const e = await rechazo(cliente(url).listar(CTX, {}));
      codigos.push(e.problema.status, e.problema.codigo);
      await new Promise<void>((r) => srv!.close(() => r()));
      srv = undefined;
    }
    expect(codigos).toEqual([
      400,
      'SOLICITUD_INVALIDA',
      403,
      'SIN_FUNCIONALIDAD',
      503,
      'SERVICIO_NO_DISPONIBLE',
    ]);
  });

  it('detalle hace GET /operaciones/{id} y deja solo los campos del contrato', async () => {
    let ruta: string | undefined;
    const url = await servidor((req, res) => {
      ruta = req.url;
      res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(DETALLE));
    });

    const d = await cliente(url).detalle(CTX, DETALLE.id);

    expect(ruta).toBe(`/operaciones/${DETALLE.id}`);
    expect(d).not.toHaveProperty('version');
    expect(d.grupoFirmaCompleta).toBe('Directorio');
    expect(d.usuarioRegistroId).toBe('a-1');
    expect(d.firmas[0]).toEqual({
      usuarioId: 'a-3',
      rutFirmante: '15975346-8',
      resultado: 'COMPLETA',
      grupoCompletado: 'Directorio',
      firmadoEn: '2026-12-14T09:02:00-03:00',
    });
    expect(d.historial[0]).not.toHaveProperty('id');
  });

  it('detalle reenvía 404 OPERACION_NO_ENCONTRADA; otro 404 o un cuerpo inválido es 503', async () => {
    const url = await servidor((_req, res) =>
      res
        .writeHead(404, { 'Content-Type': 'application/problem+json' })
        .end('{"status":404,"codigo":"OPERACION_NO_ENCONTRADA","detail":"La operación no existe"}'),
    );
    const e = await rechazo(cliente(url).detalle(CTX, DETALLE.id));
    expect(e.problema).toMatchObject({ status: 404, codigo: 'OPERACION_NO_ENCONTRADA' });
    await new Promise<void>((r) => srv!.close(() => r()));

    const url2 = await servidor((_req, res) =>
      res
        .writeHead(404, { 'Content-Type': 'application/json' })
        .end('{"codigo":"RECURSO_NO_ENCONTRADO"}'),
    );
    expect((await rechazo(cliente(url2).detalle(CTX, DETALLE.id))).problema.status).toBe(503);
    await new Promise<void>((r) => srv!.close(() => r()));

    const url3 = await servidor((_req, res) =>
      res.writeHead(200, { 'Content-Type': 'application/json' }).end('{"id":"x"}'),
    );
    expect((await rechazo(cliente(url3).detalle(CTX, DETALLE.id))).problema.status).toBe(503);
  });
});

describe('operacionesClient: anulación (spec HU-07)', () => {
  const ID = '0e000000-0000-4000-8000-000000000001';
  const ANULADA = { ...OPERACION, id: ID, estado: 'ANULADA' };
  const CTX_ANULAR = { ...CTX, funcionalidades: ['ANULAR', 'CONSULTAR'] };

  async function cerrar() {
    await new Promise<void>((r) => srv!.close(() => r()));
    srv = undefined;
  }

  it('hace POST /operaciones/{id}/anulacion sin cuerpo, con el JWT de usuario y el correlation-id', async () => {
    let pedido: { metodo?: string; ruta?: string; auth?: string; cid?: string; cuerpo?: string } =
      {};
    const url = await servidor((req, res) => {
      let cuerpo = '';
      req.on('data', (c) => (cuerpo += c));
      req.on('end', () => {
        pedido = {
          metodo: req.method,
          ruta: req.url,
          auth: req.headers.authorization,
          cid: req.headers['x-correlation-id'] as string,
          cuerpo,
        };
        res
          .writeHead(200, { 'Content-Type': 'application/json' })
          .end(JSON.stringify({ ...ANULADA, version: 3, interno: 'x' }));
      });
    });

    const op = await cliente(url).anular(CTX_ANULAR, ID);

    expect(pedido.metodo).toBe('POST');
    expect(pedido.ruta).toBe(`/operaciones/${ID}/anulacion`);
    expect(pedido.cuerpo).toBe('');
    expect(pedido.cid).toBe('cid-12345678');
    const claims = jwt.verify(pedido.auth!.replace('Bearer ', ''), SECRETO_INTERNO, {
      audience: 'tav-servicios',
      issuer: 'tav-bff',
      clockTimestamp: Math.floor(reloj().getTime() / 1000),
    }) as jwt.JwtPayload;
    expect(claims).toMatchObject({ empresaId: 'e-1', funcionalidades: ['ANULAR', 'CONSULTAR'] });
    expect(op).toEqual(ANULADA);
    expect(op).not.toHaveProperty('version');
  });

  it('reenvía 403, 404 OPERACION_NO_ENCONTRADA y 409 ESTADO_INVALIDO con su detail', async () => {
    const respuestas = [
      [403, { status: 403, codigo: 'SIN_FUNCIONALIDAD', detail: 'Sin ANULAR' }],
      [404, { status: 404, codigo: 'OPERACION_NO_ENCONTRADA', detail: 'La operación no existe' }],
      [
        409,
        {
          status: 409,
          codigo: 'ESTADO_INVALIDO',
          detail: 'La operación tiene un cargo en curso',
          instance: '/interno',
        },
      ],
    ] as const;
    for (const [status, cuerpo] of respuestas) {
      const url = await servidor((_req, res) =>
        res
          .writeHead(status, { 'Content-Type': 'application/problem+json' })
          .end(JSON.stringify(cuerpo)),
      );
      const e = await rechazo(cliente(url).anular(CTX_ANULAR, ID));
      expect(e.problema).toMatchObject({ status, codigo: cuerpo.codigo, detail: cuerpo.detail });
      expect(e.problema).not.toHaveProperty('instance');
      await cerrar();
    }
  });

  it('un 409 o 404 con otro código, un 5xx, un 401 o un cuerpo fuera del contrato → 503', async () => {
    const respuestas = [
      [409, '{"status":409,"codigo":"OTRO"}'],
      [404, '{"codigo":"RECURSO_NO_ENCONTRADO"}'],
      [500, '{"status":500,"codigo":"ERROR_INTERNO"}'],
      [401, '{"status":401,"codigo":"TOKEN_INTERNO_INVALIDO"}'],
      [200, '{"id":"x"}'],
    ] as const;
    for (const [status, cuerpo] of respuestas) {
      const url = await servidor((_req, res) =>
        res.writeHead(status, { 'Content-Type': 'application/json' }).end(cuerpo),
      );
      const e = await rechazo(cliente(url).anular(CTX_ANULAR, ID));
      expect([status, e.problema.status, e.problema.codigo]).toEqual([
        status,
        503,
        'SERVICIO_NO_DISPONIBLE',
      ]);
      await cerrar();
    }
  });

  it('timeout → 503', async () => {
    const url = await servidor(() => undefined);
    const e = await rechazo(cliente(url, 50).anular(CTX_ANULAR, ID));
    expect(e.problema).toMatchObject({ status: 503, codigo: 'SERVICIO_NO_DISPONIBLE' });
  });
});
