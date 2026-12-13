import { Router } from 'express';
import type { EstadoServicio, VerificarServicio } from '../clients/saludClient';

/**
 * GET /api/v1/salud/vivo   → liveness del BFF (no depende de otros servicios).
 * GET /api/v1/salud        → estado agregado de los microservicios (200 UP / 503 DEGRADADO).
 */
export function rutasSalud(
  servicios: Record<string, string>,
  verificar: VerificarServicio,
): Router {
  const router = Router();

  router.get('/vivo', (_req, res) => {
    res.json({ estado: 'UP' });
  });

  router.get('/', async (_req, res) => {
    const nombres = Object.keys(servicios);
    const estados = await Promise.all(nombres.map((n) => verificar(servicios[n]!)));
    const detalle: Record<string, EstadoServicio> = {};
    nombres.forEach((n, i) => (detalle[n] = estados[i]!));
    const todoUp = estados.every((e) => e === 'UP');
    res
      .status(todoUp ? 200 : 503)
      .json({ estado: todoUp ? 'UP' : 'DEGRADADO', servicios: detalle });
  });

  return router;
}
