import { Router } from 'express';
import { aRespuesta } from './auth';

/** GET /api/v1/sesion: datos de la sesión vigente (el montaje exige sesión). */
export function rutasSesion(): Router {
  const router = Router();
  router.get('/', (_req, res) => {
    res.json(aRespuesta(res.locals.sesion!));
  });
  return router;
}
