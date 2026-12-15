import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { render, screen } from '@testing-library/angular';
import { TokenVirtual, agrupar } from './token-virtual';

const URL = '/api/v1/token-virtual';

/** T15 y T26: el token virtual con reloj falso (Date.now y setInterval controlados por Jest). */
async function renderizar() {
  const vista = await render(TokenVirtual, {
    providers: [provideHttpClient(), provideHttpClientTesting()],
  });
  return { vista, http: TestBed.inject(HttpTestingController) };
}

function responder(http: HttpTestingController, codigo: string, segundosRestantes: number) {
  http.expectOne(URL).flush({ codigo, segundosRestantes });
}

function fallar(http: HttpTestingController, status: number) {
  http.expectOne(URL).flush({ codigo: 'X' }, { status, statusText: 'Error' });
}

/** Avanza el reloj de a 1 s, refrescando la vista como lo haría la app. */
function avanzar(vista: Awaited<ReturnType<typeof renderizar>>['vista'], segundos: number) {
  for (let i = 0; i < segundos; i++) {
    jest.advanceTimersByTime(1000);
  }
  vista.fixture.detectChanges();
}

describe('agrupar', () => {
  it('agrupa el código en dos bloques de 3 y conserva los ceros', () => {
    expect(agrupar('081804')).toBe('081 804');
  });
});

describe('TokenVirtual', () => {
  beforeEach(() => {
    jest.useFakeTimers({ now: new Date('2026-12-14T15:00:00Z') });
  });

  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    jest.useRealTimers();
  });

  it('muestra el código agrupado y los segundos que quedan', async () => {
    const { vista, http } = await renderizar();
    expect(screen.getByRole('status')).toHaveTextContent('Obteniendo la clave dinámica');

    responder(http, '081804', 17);
    vista.fixture.detectChanges();

    expect(screen.getByRole('heading', { name: 'Token virtual', level: 1 })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Clave dinámica' })).toBeInTheDocument();
    expect(screen.getByTestId('codigo')).toHaveTextContent('081 804');
    expect(screen.getByText('Se renueva en 17 s')).toBeInTheDocument();
    expect(screen.getByRole('progressbar')).toBeInTheDocument();
  });

  it('cuenta hacia atrás y al llegar a 0 pide el código nuevo sin recargar', async () => {
    const { vista, http } = await renderizar();
    responder(http, '081804', 3);

    avanzar(vista, 2);
    expect(screen.getByText('Se renueva en 1 s')).toBeInTheDocument();
    http.expectNone(URL);

    avanzar(vista, 1);
    responder(http, '050471', 30);
    vista.fixture.detectChanges();

    expect(screen.getByTestId('codigo')).toHaveTextContent('050 471');
    expect(screen.getByText('Se renueva en 30 s')).toBeInTheDocument();
  });

  it('un salto de 90 s (pestaña dormida) no se desfasa: vuelve a pedir', async () => {
    const { vista, http } = await renderizar();
    responder(http, '081804', 10);

    jest.setSystemTime(Date.now() + 90_000);
    avanzar(vista, 1);

    responder(http, '005924', 20);
    vista.fixture.detectChanges();
    expect(screen.getByTestId('codigo')).toHaveTextContent('005 924');
  });

  it('si el servidor repite el código con 1 s, no entra en un bucle', async () => {
    const { vista, http } = await renderizar();
    responder(http, '081804', 1);

    avanzar(vista, 1);
    responder(http, '081804', 1);
    http.expectNone(URL);

    avanzar(vista, 1);
    responder(http, '050471', 30);
    http.expectNone(URL);
  });

  it('con una petición lenta no se duplican las peticiones', async () => {
    const { vista, http } = await renderizar();
    responder(http, '081804', 1);

    avanzar(vista, 5);
    document.dispatchEvent(new Event('visibilitychange'));

    expect(http.match(URL)).toHaveLength(1);
  });

  it('al volver a la pestaña pide el código de nuevo', async () => {
    const { http } = await renderizar();
    responder(http, '081804', 20);

    document.dispatchEvent(new Event('visibilitychange'));

    responder(http, '081804', 19);
  });

  it('404 → la instalación no tiene token virtual, sin reintentos', async () => {
    const { vista, http } = await renderizar();
    fallar(http, 404);
    vista.fixture.detectChanges();

    expect(screen.getByRole('alert')).toHaveTextContent(
      'El token virtual no está disponible en esta instalación',
    );
    avanzar(vista, 60);
    http.expectNone(URL);
  });

  it('503 → error con Reintentar, que vuelve a pedir', async () => {
    const { vista, http } = await renderizar();
    fallar(http, 503);
    vista.fixture.detectChanges();

    expect(screen.getByRole('alert')).toHaveTextContent('No se pudo obtener la clave dinámica');
    avanzar(vista, 60);
    http.expectNone(URL);

    screen.getByRole('button', { name: 'Reintentar' }).click();
    responder(http, '081804', 12);
    vista.fixture.detectChanges();
    expect(screen.getByTestId('codigo')).toHaveTextContent('081 804');
  });

  it('tras un 503, al volver a la pestaña lo intenta de nuevo', async () => {
    const { vista, http } = await renderizar();
    fallar(http, 503);

    document.dispatchEvent(new Event('visibilitychange'));
    responder(http, '081804', 12);
    vista.fixture.detectChanges();

    expect(screen.getByTestId('codigo')).toHaveTextContent('081 804');
  });

  it('401 → deja de pedir (el interceptor lleva al login)', async () => {
    const { vista, http } = await renderizar();
    fallar(http, 401);

    avanzar(vista, 60);
    document.dispatchEvent(new Event('visibilitychange'));
    http.expectNone(URL);
    expect(screen.queryByTestId('codigo')).not.toBeInTheDocument();
  });

  it('al salir de la pantalla deja de contar y de pedir', async () => {
    const { vista, http } = await renderizar();
    responder(http, '081804', 2);

    vista.fixture.destroy();
    jest.advanceTimersByTime(60_000);
    document.dispatchEvent(new Event('visibilitychange'));

    http.expectNone(URL);
  });
});
