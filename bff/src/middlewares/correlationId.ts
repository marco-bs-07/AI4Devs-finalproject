import { randomUUID } from 'node:crypto';
import type { RequestHandler } from 'express';

export const CABECERA_CORRELATION_ID = 'x-correlation-id';
const FORMATO_VALIDO = /^[A-Za-z0-9-]{8,64}$/;

/** Reutiliza el X-Correlation-Id entrante (si es válido) o genera uno, y lo devuelve en la respuesta. */
export const correlationId: RequestHandler = (req, res, next) => {
  const entrante = req.header(CABECERA_CORRELATION_ID);
  const id = entrante && FORMATO_VALIDO.test(entrante) ? entrante : randomUUID();
  res.locals.correlationId = id;
  res.setHeader('X-Correlation-Id', id);
  next();
};
