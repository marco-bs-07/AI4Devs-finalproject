import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { funcionalidadGuard, invitadoGuard, sesionGuard } from './guards';
import { SESION_ANA, sesionDe } from './sesion.fixtures';
import type { Sesion } from './sesion.model';
import { SesionService } from './sesion.service';

@Component({ template: 'pagina' })
class Pagina {}

/** T19: guards de sesión y de funcionalidad. */
async function navegarCon(sesion: Sesion | null, url: string): Promise<string> {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([
        { path: 'login', canActivate: [invitadoGuard], component: Pagina },
        {
          path: '',
          canActivate: [sesionGuard],
          children: [
            { path: '', component: Pagina },
            { path: 'firma', canActivate: [funcionalidadGuard('FIRMAR')], component: Pagina },
            { path: 'registro', canActivate: [funcionalidadGuard('REGISTRAR')], component: Pagina },
          ],
        },
      ]),
    ],
  });
  const servicio = TestBed.inject(SesionService) as unknown as {
    estado: { set(s: Sesion | null): void };
  };
  servicio.estado.set(sesion);
  const harness = await RouterTestingHarness.create();
  await harness.navigateByUrl(url);
  return TestBed.inject(Router).url;
}

describe('guards', () => {
  it('sin sesión, una ruta protegida lleva a /login', async () => {
    expect(await navegarCon(null, '/registro')).toBe('/login');
  });

  it('sin sesión, /login se muestra', async () => {
    expect(await navegarCon(null, '/login')).toBe('/login');
  });

  it('con sesión, /login lleva al inicio', async () => {
    expect(await navegarCon(SESION_ANA, '/login')).toBe('/');
  });

  it('sin la funcionalidad (Ana no firma) lleva al inicio', async () => {
    expect(await navegarCon(SESION_ANA, '/firma')).toBe('/');
  });

  it('Bruno, sin REGISTRAR, al ir a /registro vuelve al inicio (HU-03)', async () => {
    const bruno = sesionDe('Bruno Apoderado', 'Inversiones Los Robles SpA', [
      'FIRMAR',
      'CONSULTAR',
    ]);
    expect(await navegarCon(bruno, '/registro')).toBe('/');
  });

  it('con la funcionalidad deja pasar', async () => {
    expect(await navegarCon(SESION_ANA, '/registro')).toBe('/registro');
  });
});
