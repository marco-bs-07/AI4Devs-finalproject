import cookieParser from 'cookie-parser';
import express, { type Express } from 'express';
import helmet from 'helmet';
import pino, { type Logger } from 'pino';
import { pinoHttp } from 'pino-http';
import type { CatalogosClient } from './clients/catalogosClient';
import type { OperacionesClient } from './clients/operacionesClient';
import type { VerificarServicio } from './clients/saludClient';
import type { UsuariosClient } from './clients/usuariosClient';
import type { Reloj } from './domain/reloj';
import { correlationId } from './middlewares/correlationId';
import { manejadorErrores, noEncontrado } from './middlewares/errores';
import { cargarSesion, requiereSesion, requiereSesionSinRenovar } from './middlewares/sesion';
import { rutasAuth } from './routes/auth';
import { rutasCatalogos } from './routes/catalogos';
import { rutasOperaciones } from './routes/operaciones';
import { rutasSalud } from './routes/salud';
import { rutasSesion } from './routes/sesion';
import { rutasTokenVirtual } from './routes/tokenVirtual';
import type { GestorSesion } from './seguridad/gestorSesion';

export interface Dependencias {
  servicios: Record<string, string>;
  verificarServicio: VerificarServicio;
  usuarios: UsuariosClient;
  catalogos: CatalogosClient;
  operaciones: OperacionesClient;
  gestorSesion: GestorSesion;
  reloj: Reloj;
  log?: Logger;
}

/** Crea la app Express sin escuchar (los tests la usan con Supertest). */
export function crearApp(deps: Dependencias): Express {
  const log = deps.log ?? pino({ level: 'silent' });
  const app = express();
  const sesion = requiereSesion(deps.gestorSesion);

  app.disable('x-powered-by');
  app.set('trust proxy', 1); // un único salto de confianza: nginx (otro contenedor de tav-net)
  app.use(helmet());
  app.use(correlationId);
  app.use(
    pinoHttp({
      logger: log,
      customProps: (_req, res) => ({ correlationId: res.locals.correlationId }),
      redact: [
        'req.headers.cookie',
        'req.headers.authorization',
        'res.headers["set-cookie"]',
        'req.body.password',
        'res.body.codigo', // token virtual (HU-10): defensa si algún día se registra el cuerpo
      ],
    }),
  );
  app.use(express.json({ limit: '100kb' }));
  app.use(cookieParser());
  app.use(cargarSesion(deps.gestorSesion));

  app.use('/api/v1/auth', rutasAuth(deps.usuarios, deps.gestorSesion, deps.reloj));
  app.use('/api/v1/sesion', sesion, rutasSesion());
  app.use('/api/v1/catalogos', sesion, rutasCatalogos(deps.catalogos, deps.reloj));
  app.use('/api/v1/operaciones', sesion, rutasOperaciones(deps.operaciones));
  app.use('/api/v1/token-virtual', requiereSesionSinRenovar, rutasTokenVirtual(deps.usuarios));
  app.use('/api/v1/salud', rutasSalud(deps.servicios, deps.verificarServicio, sesion));

  app.use(noEncontrado);
  app.use(manejadorErrores(log));
  return app;
}
