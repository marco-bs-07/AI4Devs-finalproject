import { HttpErrorResponse, type HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { SesionService } from '../auth/sesion.service';

/** Envía la cookie de sesión y un X-Correlation-Id por petición. */
export const credencialesInterceptor: HttpInterceptorFn = (req, next) =>
  next(
    req.clone({
      withCredentials: true,
      setHeaders: { 'X-Correlation-Id': crypto.randomUUID() },
    }),
  );

/** Rutas cuyo 401 es parte del flujo normal y no deben redirigir (evita bucles). */
const SIN_REDIRECCION = ['/api/v1/auth/login', '/api/v1/sesion'];

/** 401 en cualquier otra llamada = sesión expirada: limpiar y volver al login. */
export const noAutenticadoInterceptor: HttpInterceptorFn = (req, next) => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  return next(req).pipe(
    catchError((error: unknown) => {
      if (
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        !SIN_REDIRECCION.some((ruta) => req.url.endsWith(ruta))
      ) {
        sesion.limpiar();
        void router.navigate(['/login']);
      }
      return throwError(() => error);
    }),
  );
};
