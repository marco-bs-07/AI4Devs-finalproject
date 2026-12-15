import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { render, screen, within } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { SESION_ANA, sesionDe } from '../auth/sesion.fixtures';
import type { Sesion } from '../auth/sesion.model';
import { SesionService } from '../auth/sesion.service';
import { Layout } from './layout';

/** T20: cabecera y menú perfilado por la empresa activa. */
async function renderizar(sesion: Sesion) {
  const vista = await render(Layout, {
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    configureTestBed: () => {
      const s = TestBed.inject(SesionService) as unknown as { estado: { set(v: Sesion): void } };
      s.estado.set(sesion);
    },
  });
  return { vista, http: TestBed.inject(HttpTestingController) };
}

const opcionesMenu = () =>
  within(screen.getByRole('navigation', { name: 'Menú principal' }))
    .queryAllByRole('link')
    .map((a) => a.textContent?.trim());

describe('Layout', () => {
  it('Ana (delegada) ve su nombre, la empresa y el menú sin Firmar', async () => {
    await renderizar(SESION_ANA);

    expect(screen.getByText('Ana Delegada')).toBeInTheDocument();
    expect(screen.getByText('Inversiones Los Robles SpA')).toBeInTheDocument();
    expect(opcionesMenu()).toEqual(['Registrar', 'Liberar', 'Consultar']);
  });

  it('Bruno (apoderado: FIRMAR y CONSULTAR) no ve Registrar (HU-03)', async () => {
    await renderizar(
      sesionDe(
        'Bruno Apoderado',
        'Inversiones Los Robles SpA',
        ['FIRMAR', 'CONSULTAR'],
        'APODERADO',
      ),
    );

    expect(opcionesMenu()).toEqual(['Firmar', 'Consultar', 'Token virtual']);
  });

  it('un delegado con FIRMAR no ve Firmar: firmar exige ser apoderado (HU-04, RN-08)', async () => {
    await renderizar(sesionDe('Delegado', 'Inversiones Los Robles SpA', ['FIRMAR', 'CONSULTAR']));

    expect(opcionesMenu()).toEqual(['Consultar']);
  });

  it('Elena entra con Comercial Pacífico como delegada (Registrar y Consultar)', async () => {
    await renderizar(
      sesionDe('Elena Apoderada', 'Comercial Pacífico Ltda.', ['REGISTRAR', 'CONSULTAR']),
    );

    expect(screen.getByText('Comercial Pacífico Ltda.')).toBeInTheDocument();
    expect(opcionesMenu()).toEqual(['Registrar', 'Consultar']);
  });

  it('Carla (apoderada) ve Token virtual en el menú (HU-10)', async () => {
    await renderizar(
      sesionDe(
        'Carla Apoderada',
        'Inversiones Los Robles SpA',
        ['FIRMAR', 'CONSULTAR'],
        'APODERADO',
      ),
    );

    expect(opcionesMenu()).toEqual(['Firmar', 'Consultar', 'Token virtual']);
    expect(screen.getByRole('link', { name: 'Token virtual' })).toHaveAttribute(
      'href',
      '/token-virtual',
    );
  });

  it('sin funcionalidades muestra el aviso', async () => {
    await renderizar(sesionDe('Felipe Sinpoder', 'Inversiones Los Robles SpA', []));

    expect(opcionesMenu()).toEqual([]);
    expect(
      screen.getByText('No tiene funcionalidades habilitadas en esta empresa'),
    ).toBeInTheDocument();
  });

  it('Cerrar sesión llama al logout, limpia la sesión y vuelve al login', async () => {
    const { http } = await renderizar(SESION_ANA);
    const navegar = jest.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    await userEvent.setup().click(screen.getByRole('button', { name: 'Cerrar sesión' }));
    http
      .expectOne({ method: 'POST', url: '/api/v1/auth/logout' })
      .flush(null, { status: 204, statusText: 'No Content' });
    await new Promise((r) => setTimeout(r));

    expect(TestBed.inject(SesionService).sesion()).toBeNull();
    expect(navegar).toHaveBeenCalledWith(['/login']);
  });
});
