import { inject } from '@angular/core';
import { type CanActivateFn, Router } from '@angular/router';
import type { Funcionalidad } from './sesion.model';
import { SesionService } from './sesion.service';

/** Sin sesión → /login. */
export const sesionGuard: CanActivateFn = () =>
  inject(SesionService).autenticado() || inject(Router).createUrlTree(['/login']);

/** Con sesión, /login lleva al inicio. */
export const invitadoGuard: CanActivateFn = () =>
  !inject(SesionService).autenticado() || inject(Router).createUrlTree(['/']);

/** Sin la funcionalidad en la empresa activa → inicio (RN-07; el BFF vuelve a validar). */
export const funcionalidadGuard =
  (funcionalidad: Funcionalidad): CanActivateFn =>
  () =>
    inject(SesionService).tieneFuncionalidad(funcionalidad) || inject(Router).createUrlTree(['/']);

/** Sin ser APODERADO en la empresa activa → inicio (token virtual, HU-10; el BFF vuelve a validar). */
export const apoderadoGuard: CanActivateFn = () =>
  inject(SesionService).esApoderado() || inject(Router).createUrlTree(['/']);
