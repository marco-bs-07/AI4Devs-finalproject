import { Router, type RequestHandler } from 'express';
import type { OperacionesClient } from '../clients/operacionesClient';
import type { UsuariosClient } from '../clients/usuariosClient';
import { validarLoteFirma } from '../domain/firma';
import { validarLoteLiberacion } from '../domain/liberacion';
import { problema, ProblemaHttp } from '../domain/problema';
import { validarRegistro } from '../domain/registro';
import { autorizar } from '../middlewares/sesion';
import { contextoDe } from './catalogos';

/** RN-08: firmar exige ser APODERADO en la empresa activa (además de FIRMAR). */
const soloApoderado: RequestHandler = (_req, res, next) => {
  if (res.locals.sesion?.empresaActiva.tipo !== 'APODERADO') {
    next(
      new ProblemaHttp(
        problema(
          403,
          'SIN_FUNCIONALIDAD',
          'Sin funcionalidad',
          'Solo un apoderado de la empresa activa puede firmar',
        ),
      ),
    );
    return;
  }
  next();
};

/**
 * POST /api/v1/operaciones (spec HU-03). El montaje exige sesión; aquí se exige REGISTRAR antes de mirar el
 * cuerpo (403 sin llamar al servicio). La empresa y el usuario salen de la sesión, nunca del cuerpo. Sin PUT,
 * PATCH ni DELETE (RN-22): esas rutas no existen (404).
 */
export function rutasOperaciones(operaciones: OperacionesClient, usuarios: UsuariosClient): Router {
  const router = Router();

  router.post('/', autorizar('REGISTRAR'), async (req, res) => {
    const validacion = validarRegistro(req.body);
    if (!validacion.ok) {
      throw new ProblemaHttp(
        problema(
          400,
          validacion.codigo,
          'Solicitud inválida',
          'Revise los campos indicados',
          validacion.errores,
        ),
      );
    }
    const operacion = await operaciones.registrar(contextoDe(res.locals.sesion!), validacion.datos);
    res.status(201).json(operacion);
  });

  /**
   * POST /api/v1/operaciones/firmas (spec HU-04), en este orden para no gastar el TOTP en vano: autorización →
   * lote → TOTP (ms-usuarios lo consume) → ms-operaciones. Un TOTP inválido → 401 TOTP_INVALIDO, que el
   * frontend no trata como sesión vencida.
   */
  router.post('/firmas', autorizar('FIRMAR'), soloApoderado, async (req, res) => {
    const validacion = validarLoteFirma(req.body);
    if (!validacion.ok) throw new ProblemaHttp(validacion.problema);
    const contexto = contextoDe(res.locals.sesion!);
    const valido = await usuarios.validarTotp(contexto, validacion.datos.codigoTotp);
    if (!valido) {
      throw new ProblemaHttp(
        problema(401, 'TOTP_INVALIDO', 'Clave dinámica inválida', 'Clave dinámica inválida'),
      );
    }
    res.json(await operaciones.firmar(contexto, validacion.datos.operacionIds));
  });

  /** GET /api/v1/operaciones/bandeja-firma (spec HU-04): misma autorización que la firma. */
  router.get('/bandeja-firma', autorizar('FIRMAR'), soloApoderado, async (_req, res) => {
    res.json(await operaciones.bandejaFirma(contextoDe(res.locals.sesion!)));
  });

  /**
   * POST /api/v1/operaciones/liberaciones (spec HU-05): LIBERAR, delegado o apoderado (sin soloApoderado) y sin
   * TOTP (RN-15). La autorización va antes que el lote: 403 sin mirar el cuerpo ni llamar al servicio.
   */
  router.post('/liberaciones', autorizar('LIBERAR'), async (req, res) => {
    const validacion = validarLoteLiberacion(req.body);
    if (!validacion.ok) throw new ProblemaHttp(validacion.problema);
    res.json(await operaciones.liberar(contextoDe(res.locals.sesion!), validacion.operacionIds));
  });

  /** GET /api/v1/operaciones/bandeja-liberacion (spec HU-05): misma autorización que la liberación. */
  router.get('/bandeja-liberacion', autorizar('LIBERAR'), async (_req, res) => {
    res.json(await operaciones.bandejaLiberacion(contextoDe(res.locals.sesion!)));
  });

  return router;
}
