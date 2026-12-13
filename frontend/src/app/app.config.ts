import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import {
  type ApplicationConfig,
  inject,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
  provideZoneChangeDetection,
} from '@angular/core';
import { provideRouter, withComponentInputBinding } from '@angular/router';

import { routes } from './app.routes';
import { SesionService } from './core/auth/sesion.service';
import { credencialesInterceptor, noAutenticadoInterceptor } from './core/http/interceptores';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideZoneChangeDetection({ eventCoalescing: true }),
    provideRouter(routes, withComponentInputBinding()),
    provideHttpClient(
      withFetch(),
      withInterceptors([credencialesInterceptor, noAutenticadoInterceptor]),
    ),
    // Recupera la sesión (cookie httpOnly) antes de evaluar los guards
    provideAppInitializer(() => inject(SesionService).cargar()),
  ],
};
