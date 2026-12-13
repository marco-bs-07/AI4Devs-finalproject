import { AsyncLocalStorage } from 'node:async_hooks';
import { randomUUID } from 'node:crypto';
import type { RequestHandler } from 'express';

export const CABECERA_CORRELATION_ID = 'x-correlation-id';
const FORMATO_VALIDO = /^[A-Za-z0-9-]{8,64}$/;

const almacen = new AsyncLocalStorage<string>();

/** Correlation-id de la petición en curso (para propagarlo a los microservicios desde los clientes). */
export const correlationIdActual = (): string | undefined => almacen.getStore();

/**
 * Reutiliza el X-Correlation-Id entrante (si es válido) o genera uno, lo devuelve en la respuesta y lo deja
 * disponible para toda la petición mediante AsyncLocalStorage.
 */
export const correlationId: RequestHandler = (req, res, next) => {
  const entrante = req.header(CABECERA_CORRELATION_ID);
  const id = entrante && FORMATO_VALIDO.test(entrante) ? entrante : randomUUID();
  res.locals.correlationId = id;
  res.setHeader('X-Correlation-Id', id);
  almacen.run(id, next);
};
