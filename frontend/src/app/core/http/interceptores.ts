import { HttpErrorResponse, type HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { SesionService } from '../auth/sesion.service';

/**
 * UUID v4. `crypto.randomUUID` solo existe en contextos seguros (HTTPS, localhost); si el portal se abre por
 * HTTP con la IP o el nombre del equipo se usa `getRandomValues`, que está disponible siempre.
 */
export function nuevoCorrelationId(
  c: Pick<Crypto, 'getRandomValues'> & Partial<Crypto> = crypto,
): string {
  if (typeof c.randomUUID === 'function') return c.randomUUID();
  const b = c.getRandomValues(new Uint8Array(16));
  b[6] = (b[6]! & 0x0f) | 0x40;
  b[8] = (b[8]! & 0x3f) | 0x80;
  const h = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('');
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
}

/** Envía la cookie de sesión y un X-Correlation-Id por petición. */
export const credencialesInterceptor: HttpInterceptorFn = (req, next) =>
  next(
    req.clone({
      withCredentials: true,
      setHeaders: { 'X-Correlation-Id': nuevoCorrelationId() },
    }),
  );

/** Rutas cuyo 401 es parte del flujo normal y no deben redirigir (evita bucles). */
const SIN_REDIRECCION = ['/api/v1/auth/login', '/api/v1/sesion'];

/** 401 TOTP_INVALIDO (HU-04): la clave dinámica era incorrecta, la sesión sigue viva. */
const esTotpInvalido = (error: HttpErrorResponse): boolean =>
  (error.error as { codigo?: unknown } | null)?.codigo === 'TOTP_INVALIDO';

/**
 * 401 en cualquier otra llamada = sesión expirada: limpiar y volver al login. Salvo TOTP_INVALIDO, que lo
 * resuelve la pantalla de firma.
 */
export const noAutenticadoInterceptor: HttpInterceptorFn = (req, next) => {
  const sesion = inject(SesionService);
  const router = inject(Router);
  return next(req).pipe(
    catchError((error: unknown) => {
      if (
        error instanceof HttpErrorResponse &&
        error.status === 401 &&
        !esTotpInvalido(error) &&
        !SIN_REDIRECCION.some((ruta) => req.url.endsWith(ruta))
      ) {
        sesion.limpiar();
        void router.navigate(['/login']);
      }
      return throwError(() => error);
    }),
  );
};
