import type { ErrorRequestHandler, RequestHandler } from 'express';
import type { Logger } from 'pino';
import { problema, ProblemaHttp } from '../domain/problema';

const TIPO = 'application/problem+json';

export const noEncontrado: RequestHandler = (req, res) => {
  res
    .status(404)
    .type(TIPO)
    .json(
      problema(404, 'RECURSO_NO_ENCONTRADO', 'Recurso no encontrado', `${req.method} ${req.path}`),
    );
};

/** Manejador final: todo error sale como RFC 7807 y nunca filtra el stack trace. */
export function manejadorErrores(log: Logger): ErrorRequestHandler {
  return (err, _req, res, _next) => {
    if (err instanceof ProblemaHttp) {
      if (err.problema.status >= 500) {
        log.error(
          {
            codigo: err.problema.codigo,
            causa: err.causa,
            correlationId: res.locals.correlationId,
          },
          'falla de un servicio',
        );
      }
      res.status(err.problema.status).type(TIPO).json(err.problema);
      return;
    }
    if (err?.type === 'entity.parse.failed') {
      res
        .status(400)
        .type(TIPO)
        .json(
          problema(400, 'SOLICITUD_INVALIDA', 'JSON mal formado', 'Revise el cuerpo', [
            { campo: 'body', codigo: 'VALOR_INVALIDO' },
          ]),
        );
      return;
    }
    log.error({ err, correlationId: res.locals.correlationId }, 'error no controlado');
    res
      .status(500)
      .type(TIPO)
      .json(problema(500, 'ERROR_INTERNO', 'Error interno'));
  };
}
