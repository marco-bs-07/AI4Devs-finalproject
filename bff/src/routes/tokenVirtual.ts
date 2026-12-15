import { Router } from 'express';
import type { UsuariosClient } from '../clients/usuariosClient';
import { problema, ProblemaHttp } from '../domain/problema';
import { contextoDe } from './catalogos';

/**
 * GET /api/v1/token-virtual (spec HU-10): el código vigente del propio usuario, solo si es APODERADO en la
 * empresa activa (decisiones 1, 2 y 4). El montaje exige sesión sin renovarla (decisión 3). ms-usuarios
 * vuelve a validar el usuario y el tipo con el JWT interno. El código nunca se cachea ni se registra: pino-http
 * no registra cuerpos de respuesta (lo prueba tokenVirtual.test.ts) y el cliente no pone el cuerpo en la causa.
 */
export function rutasTokenVirtual(usuarios: UsuariosClient): Router {
  const router = Router();

  router.get('/', async (_req, res) => {
    const sesion = res.locals.sesion!;
    if (sesion.empresaActiva.tipo !== 'APODERADO') {
      throw new ProblemaHttp(
        problema(
          403,
          'SIN_FUNCIONALIDAD',
          'Sin funcionalidad',
          'El token virtual es solo para apoderados de la empresa activa',
        ),
      );
    }
    const { codigo, segundosRestantes } = await usuarios.totpActual(contextoDe(sesion));
    res.set('Cache-Control', 'no-store').json({ codigo, segundosRestantes });
  });

  return router;
}
