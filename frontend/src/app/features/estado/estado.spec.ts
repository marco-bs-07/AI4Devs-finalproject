import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { render, screen } from '@testing-library/angular';
import { Inicio } from './inicio';

async function renderizar() {
  const vista = await render(Inicio, {
    providers: [provideHttpClient(), provideHttpClientTesting()],
  });
  return { vista, http: TestBed.inject(HttpTestingController) };
}

describe('Inicio', () => {
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('muestra el estado de cada servicio cuando todo está UP', async () => {
    const { vista, http } = await renderizar();

    http
      .expectOne('/api/v1/salud')
      .flush({ estado: 'UP', servicios: { 'ms-usuarios': 'UP', 'ms-operaciones': 'UP' } });
    vista.detectChanges();

    expect(screen.getByRole('status')).toHaveTextContent('Todos los servicios están operativos.');
    expect(screen.getByText('ms-usuarios')).toBeInTheDocument();
  });

  it('informa servicios caídos cuando el BFF responde 503', async () => {
    const { vista, http } = await renderizar();

    http
      .expectOne('/api/v1/salud')
      .flush(
        { estado: 'DEGRADADO', servicios: { 'ms-usuarios': 'UP', 'ms-bancos': 'DOWN' } },
        { status: 503, statusText: 'Service Unavailable' },
      );
    vista.detectChanges();

    expect(screen.getByRole('status')).toHaveTextContent('Hay servicios no disponibles.');
    expect(screen.getByText('DOWN')).toHaveClass('caido');
  });

  it('informa sin conexión si el BFF no responde', async () => {
    const { vista, http } = await renderizar();

    http.expectOne('/api/v1/salud').error(new ProgressEvent('error'));
    vista.detectChanges();

    expect(screen.getByRole('status')).toHaveTextContent('No hay conexión con el portal.');
  });
});
