import { Router } from 'express';
import type { OperacionesClient } from '../clients/operacionesClient';
import { problema, ProblemaHttp } from '../domain/problema';
import { validarRegistro } from '../domain/registro';
import { autorizar } from '../middlewares/sesion';
import { contextoDe } from './catalogos';

/**
 * POST /api/v1/operaciones (spec HU-03). El montaje exige sesión; aquí se exige REGISTRAR antes de mirar el
 * cuerpo (403 sin llamar al servicio). La empresa y el usuario salen de la sesión, nunca del cuerpo. Sin PUT,
 * PATCH ni DELETE (RN-22): esas rutas no existen (404).
 */
export function rutasOperaciones(operaciones: OperacionesClient): Router {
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

  return router;
}
