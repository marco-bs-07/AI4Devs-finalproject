import type { RequestHandler } from 'express';
import { problema, ProblemaHttp } from '../domain/problema';
import type { DatosSesion, Funcionalidad } from '../domain/sesion';
import { COOKIE_SESION, type GestorSesion } from '../seguridad/gestorSesion';

declare module 'express-serve-static-core' {
  interface Locals {
    sesion?: DatosSesion;
  }
}

/** Lee la cookie de sesión (si es válida) y la deja en res.locals.sesion. No rechaza. */
export const cargarSesion =
  (gestor: GestorSesion): RequestHandler =>
  (req, res, next) => {
    const datos = gestor.leer(req.cookies?.[COOKIE_SESION]);
    if (datos) res.locals.sesion = datos;
    next();
  };

/** Exige sesión (401 NO_AUTENTICADO) y la renueva: ventana deslizante de inactividad. */
export const requiereSesion =
  (gestor: GestorSesion): RequestHandler =>
  (_req, res, next) => {
    const datos = res.locals.sesion;
    if (!datos) {
      next(new ProblemaHttp(problema(401, 'NO_AUTENTICADO', 'No autenticado', 'Inicie sesión')));
      return;
    }
    gestor.emitir(res, datos);
    next();
  };

/**
 * Exige sesión como requiereSesion, pero sin renovarla (decisión 3 de HU-10): una pestaña que consulta sola
 * (el token virtual cada 30 s) no mantiene viva la sesión; caduca a los 15 min sin otra actividad.
 */
export const requiereSesionSinRenovar: RequestHandler = (_req, res, next) => {
  if (!res.locals.sesion) {
    next(new ProblemaHttp(problema(401, 'NO_AUTENTICADO', 'No autenticado', 'Inicie sesión')));
    return;
  }
  next();
};

/** RN-07: la funcionalidad debe estar asignada en la empresa activa (403 SIN_FUNCIONALIDAD). */
export const autorizar =
  (funcionalidad: Funcionalidad): RequestHandler =>
  (_req, res, next) => {
    if (!res.locals.sesion?.empresaActiva.funcionalidades.includes(funcionalidad)) {
      next(
        new ProblemaHttp(
          problema(
            403,
            'SIN_FUNCIONALIDAD',
            'Sin funcionalidad',
            `No tiene la funcionalidad ${funcionalidad} en la empresa activa`,
          ),
        ),
      );
      return;
    }
    next();
  };
