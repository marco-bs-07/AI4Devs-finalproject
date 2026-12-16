import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import {
  ActivatedRoute,
  convertToParamMap,
  provideRouter,
  Router,
  type Params,
} from '@angular/router';
import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { BehaviorSubject } from 'rxjs';
import { ConsultaOperaciones, filtroDesdeQuery } from './consulta-operaciones';
import type { OperacionResumen, PaginaOperaciones } from './consulta.model';

const fila = (i: number, extra: Partial<OperacionResumen> = {}): OperacionResumen => ({
  id: `0e000000-0000-4000-8000-${String(i).padStart(12, '0')}`,
  numero: 1000 + i,
  cuentaCargo: '0011223344',
  nombreBeneficiario: `Beneficiario ${i}`,
  bancoAbonoNombre: 'Banco Cordillera',
  monto: 120_000_000,
  fechaCurse: '2026-12-14',
  estado: 'FIRMADA',
  estadoCargo: 'SIN_CARGO',
  ...extra,
});

const pagina = (
  contenido: OperacionResumen[],
  extra: Partial<PaginaOperaciones> = {},
): PaginaOperaciones => ({
  contenido,
  pagina: 0,
  tamano: 20,
  totalElementos: contenido.length,
  totalPaginas: contenido.length ? 1 : 0,
  ...extra,
});

async function renderizar(query: Params = {}) {
  const params = new BehaviorSubject(convertToParamMap(query));
  const vista = await render(ConsultaOperaciones, {
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: ActivatedRoute, useValue: { queryParamMap: params.asObservable() } },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const router = TestBed.inject(Router);
  const navegar = jest.spyOn(router, 'navigate').mockResolvedValue(true);
  return { vista, http, navegar, params, usuario: userEvent.setup() };
}

describe('filtroDesdeQuery (spec HU-06)', () => {
  it('toma solo valores válidos; los manipulados vuelven al valor por defecto', () => {
    expect(
      filtroDesdeQuery(
        convertToParamMap({
          estado: 'FIRMADA',
          desde: '2026-12-01',
          hasta: '2026-12-31',
          pagina: '2',
          tamano: '50',
        }),
      ),
    ).toEqual({
      estado: 'FIRMADA',
      desde: '2026-12-01',
      hasta: '2026-12-31',
      pagina: 2,
      tamano: 50,
    });
    expect(
      filtroDesdeQuery(
        convertToParamMap({ estado: 'x', desde: '2026-02-30', pagina: 'abc', tamano: '7' }),
      ),
    ).toEqual({});
    expect(
      filtroDesdeQuery(convertToParamMap({ desde: '2026-12-31', hasta: '2026-12-01' })),
    ).toEqual({});
  });

  it('un rango de más de 366 días se descarta; 366 exactos se aceptan', () => {
    expect(
      filtroDesdeQuery(convertToParamMap({ desde: '2025-01-01', hasta: '2026-12-31' })),
    ).toEqual({});
    expect(
      filtroDesdeQuery(convertToParamMap({ desde: '2024-01-01', hasta: '2024-12-31' })),
    ).toEqual({ desde: '2024-01-01', hasta: '2024-12-31' });
    expect(
      filtroDesdeQuery(convertToParamMap({ desde: '2024-01-01', hasta: '2025-01-01' })),
    ).toEqual({});
  });
});

describe('ConsultaOperaciones (spec HU-06)', () => {
  it('sin filtros pide la primera página y muestra la tabla con la cuenta completa (D4)', async () => {
    const { http } = await renderizar();

    const req = http.expectOne((r) => r.url === '/api/v1/operaciones');
    expect(req.request.params.keys()).toEqual([]);
    req.flush(pagina([fila(2), fila(1, { estado: 'LIBERADA' })]));

    expect(
      await screen.findByRole('link', { name: 'Ver detalle de la operación 1002' }),
    ).toBeInTheDocument();
    expect(screen.getAllByText('0011223344')).toHaveLength(2);
    expect(screen.queryByText('****3344')).not.toBeInTheDocument();
    expect(screen.getAllByText('$120.000.000')).toHaveLength(2);
    expect(screen.getByText('Liberada')).toBeInTheDocument();
    expect(screen.getAllByText('14/12/2026')).toHaveLength(2);
  });

  it('con filtros en la query string los envía al BFF y los carga en el formulario', async () => {
    const { http } = await renderizar({ estado: 'FIRMADA', desde: '2026-12-01', pagina: '1' });

    const req = http.expectOne((r) => r.url === '/api/v1/operaciones');
    expect(req.request.params.get('estado')).toBe('FIRMADA');
    expect(req.request.params.get('desde')).toBe('2026-12-01');
    expect(req.request.params.get('pagina')).toBe('1');
    req.flush(pagina([], { pagina: 1, totalElementos: 21 }));

    expect(
      await screen.findByText('No hay operaciones para los filtros indicados'),
    ).toBeInTheDocument();
    expect((screen.getByLabelText('Curse desde') as HTMLInputElement).value).toBe('01-12-2026');
  });

  it('buscar navega con los filtros del formulario y vuelve a la primera página', async () => {
    const { http, navegar, usuario } = await renderizar({ pagina: '3' });
    http.expectOne((r) => r.url === '/api/v1/operaciones').flush(pagina([fila(1)]));

    await usuario.click(screen.getByRole('combobox', { name: 'Estado' }));
    await usuario.click(await screen.findByRole('option', { name: 'Firmada' }));
    await usuario.type(screen.getByLabelText('Curse desde'), '01-12-2026');
    await usuario.type(screen.getByLabelText('Curse hasta'), '31-12-2026');
    await usuario.click(screen.getByRole('button', { name: 'Buscar' }));

    expect(navegar).toHaveBeenCalledWith(
      [],
      expect.objectContaining({
        queryParams: { estado: 'FIRMADA', desde: '2026-12-01', hasta: '2026-12-31' },
        onSameUrlNavigation: 'reload',
      }),
    );
  });

  it('un rango de más de 366 días muestra el error y deshabilita Buscar', async () => {
    const { http, usuario } = await renderizar();
    http.expectOne((r) => r.url === '/api/v1/operaciones').flush(pagina([]));

    await usuario.type(screen.getByLabelText('Curse desde'), '01-01-2025');
    await usuario.type(screen.getByLabelText('Curse hasta'), '31-12-2026');
    await usuario.tab();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'El rango de fechas no puede superar 366 días',
    );
    expect(screen.getByRole('button', { name: 'Buscar' })).toBeDisabled();
  });

  it('un rango invertido muestra el error y deshabilita Buscar', async () => {
    const { http, usuario } = await renderizar();
    http.expectOne((r) => r.url === '/api/v1/operaciones').flush(pagina([]));

    await usuario.type(screen.getByLabelText('Curse desde'), '31-12-2026');
    await usuario.type(screen.getByLabelText('Curse hasta'), '01-12-2026');
    await usuario.tab();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'La fecha "desde" no puede ser posterior a la fecha "hasta"',
    );
    expect(screen.getByRole('button', { name: 'Buscar' })).toBeDisabled();
  });

  it('limpiar navega sin filtros', async () => {
    const { http, navegar, usuario } = await renderizar({ estado: 'FIRMADA' });
    http.expectOne((r) => r.url === '/api/v1/operaciones').flush(pagina([]));

    await usuario.click(screen.getByRole('button', { name: 'Limpiar' }));

    expect(navegar).toHaveBeenCalledWith([], expect.objectContaining({ queryParams: {} }));
  });

  it('el paginador navega a la página siguiente conservando los filtros', async () => {
    const { http, navegar, usuario } = await renderizar({ estado: 'FIRMADA' });
    http
      .expectOne((r) => r.url === '/api/v1/operaciones')
      .flush(
        pagina(
          Array.from({ length: 20 }, (_, i) => fila(i)),
          { totalElementos: 25, totalPaginas: 2 },
        ),
      );

    await usuario.click(await screen.findByRole('button', { name: /siguiente|next/i }));

    expect(navegar).toHaveBeenCalledWith(
      [],
      expect.objectContaining({
        queryParams: { estado: 'FIRMADA', pagina: 1 },
      }),
    );
  });

  it('al cambiar la query string vuelve a consultar', async () => {
    const { http, params } = await renderizar();
    http.expectOne((r) => r.url === '/api/v1/operaciones').flush(pagina([]));

    params.next(convertToParamMap({ estado: 'RECHAZADA' }));

    const req = http.expectOne((r) => r.url === '/api/v1/operaciones');
    expect(req.request.params.get('estado')).toBe('RECHAZADA');
  });

  it('error del BFF muestra el aviso y Reintentar', async () => {
    const { http } = await renderizar();

    http
      .expectOne((r) => r.url === '/api/v1/operaciones')
      .flush({ codigo: 'SERVICIO_NO_DISPONIBLE' }, { status: 503, statusText: 'x' });

    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo cargar la consulta');
    expect(screen.getByRole('button', { name: 'Reintentar' })).toBeInTheDocument();
  });
});
