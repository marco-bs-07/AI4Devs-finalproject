import type { Response } from 'express';
import jwt from 'jsonwebtoken';
import type { DatosSesion } from '../domain/sesion';
import { segundos, type Reloj } from '../domain/reloj';

export const COOKIE_SESION = 'TAV_SESSION'; // nombre del readme §4
const EMISOR = 'tav-portal'; // distinto del JWT interno: uno nunca vale como el otro
export const INACTIVIDAD_S = 15 * 60;
export const TOPE_ABSOLUTO_S = 8 * 60 * 60;

export interface GestorSesion {
  emitir(res: Response, datos: DatosSesion): void;
  leer(token: unknown): DatosSesion | null;
  borrar(res: Response): void;
}

/**
 * Sesión sin estado en una cookie httpOnly con un JWT HS256. Ventana deslizante de 15 min (se reemite
 * en cada petición autenticada) con tope absoluto de 8 h desde el login (spec HU-01).
 */
export function crearGestorSesion(
  secreto: string,
  reloj: Reloj,
  cookieSecure: boolean,
): GestorSesion {
  const opcionesCookie = {
    httpOnly: true,
    sameSite: 'strict' as const,
    secure: cookieSecure,
    path: '/',
  };

  return {
    emitir(res, datos) {
      const ahora = segundos(reloj);
      const exp = Math.min(ahora + INACTIVIDAD_S, datos.inicioLogin + TOPE_ABSOLUTO_S);
      const token = jwt.sign(
        { ...datos, iss: EMISOR, aud: EMISOR, sub: datos.usuario.id, iat: ahora, exp },
        secreto,
        { algorithm: 'HS256' },
      );
      res.cookie(COOKIE_SESION, token, { ...opcionesCookie, maxAge: (exp - ahora) * 1000 });
    },

    leer(token) {
      if (typeof token !== 'string' || token.length === 0) return null;
      try {
        const claims = jwt.verify(token, secreto, {
          algorithms: ['HS256'],
          issuer: EMISOR,
          audience: EMISOR,
          clockTimestamp: segundos(reloj),
        }) as jwt.JwtPayload & DatosSesion;
        if (typeof claims.inicioLogin !== 'number') return null;
        if (segundos(reloj) >= claims.inicioLogin + TOPE_ABSOLUTO_S) return null;
        const { usuario, empresaActiva, empresas, inicioLogin } = claims;
        return { usuario, empresaActiva, empresas, inicioLogin };
      } catch {
        return null;
      }
    },

    borrar(res) {
      res.clearCookie(COOKIE_SESION, opcionesCookie);
    },
  };
}
