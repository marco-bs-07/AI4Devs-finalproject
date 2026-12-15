import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { apoderadoGuard, funcionalidadGuard, invitadoGuard, sesionGuard } from './guards';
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
            {
              path: 'firma',
              canActivate: [funcionalidadGuard('FIRMAR'), apoderadoGuard],
              component: Pagina,
            },
            { path: 'registro', canActivate: [funcionalidadGuard('REGISTRAR')], component: Pagina },
            { path: 'token-virtual', canActivate: [apoderadoGuard], component: Pagina },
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

  describe('/firma: FIRMAR y apoderado (HU-04)', () => {
    it('Carla (apoderada con FIRMAR) entra', async () => {
      const carla = sesionDe('Carla', 'Inversiones Los Robles SpA', ['FIRMAR'], 'APODERADO');
      expect(await navegarCon(carla, '/firma')).toBe('/firma');
    });

    it('un delegado con FIRMAR vuelve al inicio', async () => {
      const delegado = sesionDe('Delegado', 'Inversiones Los Robles SpA', ['FIRMAR']);
      expect(await navegarCon(delegado, '/firma')).toBe('/');
    });

    it('un apoderado sin FIRMAR vuelve al inicio', async () => {
      const apoderado = sesionDe(
        'Apoderado',
        'Inversiones Los Robles SpA',
        ['CONSULTAR'],
        'APODERADO',
      );
      expect(await navegarCon(apoderado, '/firma')).toBe('/');
    });
  });

  describe('apoderadoGuard (HU-10)', () => {
    it('Carla (apoderada en la empresa activa) entra al token virtual', async () => {
      const carla = sesionDe(
        'Carla Apoderada',
        'Inversiones Los Robles SpA',
        ['FIRMAR', 'CONSULTAR'],
        'APODERADO',
      );
      expect(await navegarCon(carla, '/token-virtual')).toBe('/token-virtual');
    });

    it('Ana (delegada) vuelve al inicio', async () => {
      expect(await navegarCon(SESION_ANA, '/token-virtual')).toBe('/');
    });

    it('Elena con Comercial Pacífico (delegada) como empresa activa vuelve al inicio', async () => {
      const elena = sesionDe('Elena Apoderada', 'Comercial Pacífico Ltda.', [
        'REGISTRAR',
        'CONSULTAR',
      ]);
      expect(await navegarCon(elena, '/token-virtual')).toBe('/');
    });

    it('sin sesión lleva a /login', async () => {
      expect(await navegarCon(null, '/token-virtual')).toBe('/login');
    });
  });
});
