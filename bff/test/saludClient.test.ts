import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { crearVerificadorHttp } from '../src/clients/saludClient';

/** Servidor HTTP real que responde /actuator/health según el escenario. */
function servidor(
  manejar: (res: import('node:http').ServerResponse) => void,
): Promise<{ url: string; srv: Server }> {
  return new Promise((resolve) => {
    const srv = createServer((_req, res) => manejar(res));
    srv.listen(0, '127.0.0.1', () => {
      const { port } = srv.address() as AddressInfo;
      resolve({ url: `http://127.0.0.1:${port}`, srv });
    });
  });
}

describe('crearVerificadorHttp', () => {
  let srv: Server | undefined;
  afterEach(() => new Promise<void>((r) => (srv ? srv.close(() => r()) : r())));

  it('UP cuando actuator responde {"status":"UP"}', async () => {
    const s = await servidor((res) => res.writeHead(200).end('{"status":"UP"}'));
    srv = s.srv;
    await expect(crearVerificadorHttp(1000)(s.url)).resolves.toBe('UP');
  });

  it('DOWN cuando responde 503', async () => {
    const s = await servidor((res) => res.writeHead(503).end('{"status":"DOWN"}'));
    srv = s.srv;
    await expect(crearVerificadorHttp(1000)(s.url)).resolves.toBe('DOWN');
  });

  it('DOWN cuando el cuerpo no trae status UP o no es JSON', async () => {
    const s = await servidor((res) => res.writeHead(200).end('no-json'));
    srv = s.srv;
    await expect(crearVerificadorHttp(1000)(s.url)).resolves.toBe('DOWN');
  });

  it('DOWN por timeout si el servicio no responde a tiempo', async () => {
    const s = await servidor((res) =>
      setTimeout(() => res.writeHead(200).end('{"status":"UP"}'), 500),
    );
    srv = s.srv;
    await expect(crearVerificadorHttp(100)(s.url)).resolves.toBe('DOWN');
    srv.closeAllConnections();
  });

  it('DOWN si no hay nadie escuchando', async () => {
    await expect(crearVerificadorHttp(500)('http://127.0.0.1:1')).resolves.toBe('DOWN');
  });
});
