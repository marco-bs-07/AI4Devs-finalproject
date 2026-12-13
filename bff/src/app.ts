import express, { type Express } from 'express';
import helmet from 'helmet';
import pino, { type Logger } from 'pino';
import { pinoHttp } from 'pino-http';
import type { VerificarServicio } from './clients/saludClient';
import { correlationId } from './middlewares/correlationId';
import { manejadorErrores, noEncontrado } from './middlewares/errores';
import { rutasSalud } from './routes/salud';

export interface Dependencias {
  servicios: Record<string, string>;
  verificarServicio: VerificarServicio;
  log?: Logger;
}

/** Crea la app Express sin escuchar (los tests la usan con Supertest). */
export function crearApp(deps: Dependencias): Express {
  const log = deps.log ?? pino({ level: 'silent' });
  const app = express();

  app.disable('x-powered-by');
  app.set('trust proxy', 1); // un único salto de confianza: nginx (otro contenedor de tav-net)
  app.use(helmet());
  app.use(correlationId);
  app.use(
    pinoHttp({
      logger: log,
      customProps: (_req, res) => ({ correlationId: res.locals.correlationId }),
      redact: ['req.headers.cookie', 'req.headers.authorization', 'res.headers["set-cookie"]'],
    }),
  );
  app.use(express.json({ limit: '100kb' }));

  app.use('/api/v1/salud', rutasSalud(deps.servicios, deps.verificarServicio));

  app.use(noEncontrado);
  app.use(manejadorErrores(log));
  return app;
}
