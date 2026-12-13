import { Router, type RequestHandler } from 'express';
import type { EstadoServicio, VerificarServicio } from '../clients/saludClient';

/**
 * GET /api/v1/salud/vivo   → liveness del BFF, público (healthcheck de Docker).
 * GET /api/v1/salud        → estado de los microservicios (200 UP / 503 DEGRADADO). Requiere sesión
 *                            para no exponer la topología interna (revisión de TEC-01, hallazgo 9).
 */
export function rutasSalud(
  servicios: Record<string, string>,
  verificar: VerificarServicio,
  requiereSesion: RequestHandler,
): Router {
  const router = Router();

  router.get('/vivo', (_req, res) => {
    res.json({ estado: 'UP' });
  });

  router.get('/', requiereSesion, async (_req, res) => {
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
