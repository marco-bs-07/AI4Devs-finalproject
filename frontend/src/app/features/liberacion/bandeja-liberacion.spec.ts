import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { BandejaLiberacion, describirLiberacion, totalExacto } from './bandeja-liberacion';
import type {
  BandejaLiberacion as Bandeja,
  OperacionLiberable,
  ResultadoLiberacion,
} from './liberacion.model';

const BANDEJA = '/api/v1/operaciones/bandeja-liberacion';
const LIBERACIONES = '/api/v1/operaciones/liberaciones';

const fila = (i: number, extra: Partial<OperacionLiberable> = {}): OperacionLiberable => ({
  id: `0e000000-0000-4000-8000-${String(i).padStart(12, '0')}`,
  numero: 1000 + i,
  cuentaCargo: '0011223344',
  nombreBeneficiario: `Beneficiario ${i}`,
  bancoAbonoNombre: 'Banco Cordillera',
  monto: 30_000_000,
  fechaCurse: '2026-12-14',
  liberableAhora: true,
  ...extra,
});

const SALDOS = [
  { cuenta: '0011223344', saldo: 2_000_000_000, bloqueada: false },
  { cuenta: '0011223346', saldo: 500_000_000, bloqueada: true },
];

const bandeja = (operaciones: OperacionLiberable[], extra: Partial<Bandeja> = {}): Bandeja => ({
  corteHorario: false,
  saldos: SALDOS,
  operaciones,
  ...extra,
});

const resultado = (extra: Partial<ResultadoLiberacion>): ResultadoLiberacion => ({
  operacionId: fila(1).id,
  numero: 1001,
  resultado: 'LIBERADA',
  estado: 'LIBERADA',
  estadoCargo: 'APLICADO',
  fechaCurse: '2026-12-14',
  codigoError: null,
  mensaje: null,
  ...extra,
});

async function renderizar(datos: Bandeja) {
  const vista = await render(BandejaLiberacion, {
    providers: [provideHttpClient(), provideHttpClientTesting()],
  });
  const http = TestBed.inject(HttpTestingController);
  http.expectOne(BANDEJA).flush(datos);
  vista.fixture.detectChanges();
  return { vista, http, usuario: userEvent.setup() };
}

const casilla = (numero: number) =>
  screen.getByRole('checkbox', { name: `Seleccionar operación ${numero}` }) as HTMLInputElement;
const boton = (nombre: string) => screen.getByRole('button', { name: nombre }) as HTMLButtonElement;

describe('formato de la liberación', () => {
  it('U5 · el total se suma con BigInt, sin perder precisión sobre MAX_SAFE_INTEGER', () => {
    expect(totalExacto([30_000_000, 10_000_000])).toBe('$40.000.000');
    expect(totalExacto(Array.from({ length: 10 }, () => 999_999_999_999_999))).toBe(
      '$9.999.999.999.999.990',
    );
    expect(totalExacto([])).toBe('$0');
  });

  it('U2 · describe cada resultado: aplicado, programado con su fecha dd/mm y rechazado', () => {
    expect(describirLiberacion(resultado({}))).toBe('Liberada (cargo aplicado)');
    expect(
      describirLiberacion(resultado({ estadoCargo: 'PENDIENTE', fechaCurse: '2026-12-21' })),
    ).toBe('Liberada (cargo programado para el 21/12)');
    expect(
      describirLiberacion(
        resultado({
          resultado: 'RECHAZADA',
          estado: 'RECHAZADA',
          estadoCargo: 'RECHAZADO',
          codigoError: 'SALDO_INSUFICIENTE',
          mensaje: 'Saldo insuficiente en la cuenta cargo',
        }),
      ),
    ).toBe('Rechazada: Saldo insuficiente en la cuenta cargo');
    expect(
      describirLiberacion(
        resultado({ resultado: 'RECHAZADA', codigoError: 'TIMEOUT_CORE', mensaje: null }),
      ),
    ).toBe('Rechazada: TIMEOUT_CORE');
  });
});

describe('BandejaLiberacion (spec HU-05, T16)', () => {
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('U6 · encabezado de saldos con las cuentas enmascaradas y "Bloqueada"; tabla sin cuentas completas', async () => {
    await renderizar(bandeja([fila(1), fila(2, { monto: 10_000_000, fechaCurse: '2026-12-15' })]));

    expect(screen.getByRole('heading', { name: 'Operaciones por liberar' })).toBeTruthy();
    const saldos = screen.getByRole('region', { name: 'Saldos disponibles' });
    expect(saldos.textContent).toContain('****3344');
    expect(saldos.textContent).toContain('$2.000.000.000');
    expect(saldos.textContent).toContain('****3346');
    expect(saldos.textContent).toContain('$500.000.000');
    expect(saldos.querySelectorAll('.bloqueada')).toHaveLength(1);
    expect(saldos.querySelectorAll('li')[1]!.textContent).toContain('Bloqueada');
    expect(document.body.textContent).not.toContain('0011223344');
    expect(screen.getByText('$10.000.000')).toBeTruthy();
    expect(screen.getByText('15/12/2026')).toBeTruthy();
    expect(screen.getByText('Seleccionadas: 0/10')).toBeTruthy();
    expect(boton('Liberar seleccionadas').disabled).toBe(true);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('saldos null → "Saldos no disponibles" y la bandeja se muestra igual', async () => {
    await renderizar(bandeja([fila(1)], { saldos: null }));

    expect(screen.getByText('Saldos no disponibles')).toBeTruthy();
    expect(casilla(1001)).toBeTruthy();
  });

  it('U7 · saldos [] → "La empresa no tiene cuentas corrientes"', async () => {
    await renderizar(bandeja([], { saldos: [] }));

    expect(screen.getByText('La empresa no tiene cuentas corrientes')).toBeTruthy();
    expect(screen.getByText('No hay operaciones por liberar')).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Liberar seleccionadas' })).toBeNull();
  });

  it('desde las 16:00: alerta de corte, las de hoy deshabilitadas y las futuras seleccionables', async () => {
    const { usuario } = await renderizar(
      bandeja([fila(1, { liberableAhora: false }), fila(2, { fechaCurse: '2026-12-15' })], {
        corteHorario: true,
      }),
    );

    // Aviso estático (role=status): no se vuelve a anunciar como alerta en cada recarga
    expect(screen.getByRole('status').textContent).toContain(
      'Después de las 16:00 solo se pueden liberar operaciones con fecha de curse futura',
    );
    // Deshabilitada: el navegador ni siquiera deja hacer clic (pointer-events: none)
    expect(casilla(1001).disabled).toBe(true);
    expect(casilla(1001).checked).toBe(false);
    await usuario.click(casilla(1002));
    expect(casilla(1002).checked).toBe(true);
    expect(screen.getByText('Seleccionadas: 1/10')).toBeTruthy();
  });

  it('U1 · selecciona hasta 10; la undécima no se marca y aparece el aviso', async () => {
    const { usuario } = await renderizar(
      bandeja(Array.from({ length: 11 }, (_, i) => fila(i + 1))),
    );

    for (let i = 1; i <= 10; i++) {
      await usuario.click(casilla(1000 + i));
    }
    await usuario.click(casilla(1011));

    expect(casilla(1011).checked).toBe(false);
    expect(screen.getByText('Seleccionadas: 10/10')).toBeTruthy();
    expect(screen.getByRole('alert').textContent).toContain('Máximo 10 operaciones por lote');
  });

  it('liberación feliz: confirma con el total, envía los IDs en orden y muestra el resultado por operación', async () => {
    const { usuario, http, vista } = await renderizar(
      bandeja([
        fila(1),
        fila(2, { monto: 10_000_000 }),
        fila(3, { monto: 25_000_000, fechaCurse: '2026-12-21' }),
      ]),
    );
    await usuario.click(casilla(1003));
    await usuario.click(casilla(1001));
    await usuario.click(casilla(1002));
    await usuario.click(boton('Liberar seleccionadas'));

    const dialogo = screen.getByRole('dialog', { name: 'Confirmar liberación' });
    expect(dialogo.textContent).toContain('Va a liberar 3 operaciones por un total de $65.000.000');
    await usuario.click(boton('Liberar'));

    const peticion = http.expectOne(LIBERACIONES);
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body).toEqual({ operacionIds: [fila(1).id, fila(2).id, fila(3).id] });
    peticion.flush({
      resumen: { total: 3, exitosas: 2, rechazadas: 1 },
      resultados: [
        resultado({}),
        resultado({
          operacionId: fila(2).id,
          numero: 1002,
          resultado: 'RECHAZADA',
          estado: 'RECHAZADA',
          estadoCargo: 'RECHAZADO',
          codigoError: 'SALDO_INSUFICIENTE',
          mensaje: 'Saldo insuficiente en la cuenta cargo',
        }),
        resultado({
          operacionId: fila(3).id,
          numero: 1003,
          estadoCargo: 'PENDIENTE',
          fechaCurse: '2026-12-21',
        }),
      ],
    });
    vista.fixture.detectChanges();

    expect(screen.queryByRole('dialog', { name: 'Confirmar liberación' })).toBeNull();
    const res = screen.getByRole('dialog', { name: 'Resultado de la liberación' });
    expect(res.textContent).toContain('Liberada (cargo aplicado)');
    expect(res.textContent).toContain('Rechazada: Saldo insuficiente en la cuenta cargo');
    expect(res.textContent).toContain('Liberada (cargo programado para el 21/12)');

    // Aceptar recarga la bandeja (y los saldos) y limpia la selección
    await usuario.click(boton('Aceptar'));
    http.expectOne(BANDEJA).flush(bandeja([fila(2)]));
    vista.fixture.detectChanges();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(screen.getByText('Seleccionadas: 0/10')).toBeTruthy();
  });

  it('una sola operación: "Va a liberar 1 operación"; Cancelar cierra sin enviar', async () => {
    const { usuario, http } = await renderizar(bandeja([fila(1)]));
    await usuario.click(casilla(1001));
    await usuario.click(boton('Liberar seleccionadas'));

    expect(screen.getByRole('dialog').textContent).toContain(
      'Va a liberar 1 operación por un total de $30.000.000',
    );
    await usuario.click(boton('Cancelar'));

    expect(screen.queryByRole('dialog')).toBeNull();
    http.expectNone(LIBERACIONES);
  });

  it('U9 · Liberar se deshabilita mientras la petición está en curso: un doble click envía un solo POST', async () => {
    const { usuario, http } = await renderizar(bandeja([fila(1)]));
    await usuario.click(casilla(1001));
    await usuario.click(boton('Liberar seleccionadas'));

    await usuario.dblClick(boton('Liberar'));

    expect(boton('Liberar').disabled).toBe(true);
    expect(boton('Cancelar').disabled).toBe(true);
    const peticiones = http.match(LIBERACIONES);
    expect(peticiones).toHaveLength(1);
    peticiones[0]!.flush({ resumen: { total: 0, exitosas: 0, rechazadas: 0 }, resultados: [] });
  });

  it('U3 · un 503 muestra el mensaje y recarga la bandeja', async () => {
    const { usuario, http, vista } = await renderizar(bandeja([fila(1), fila(2)]));
    await usuario.click(casilla(1001));
    await usuario.click(boton('Liberar seleccionadas'));
    await usuario.click(boton('Liberar'));

    http
      .expectOne(LIBERACIONES)
      .flush({ codigo: 'SERVICIO_NO_DISPONIBLE' }, { status: 503, statusText: 'Unavailable' });
    http.expectOne(BANDEJA).flush(bandeja([fila(2)]));
    vista.fixture.detectChanges();

    expect(screen.queryByRole('dialog')).toBeNull();
    expect(screen.getByRole('alert').textContent).toContain(
      'No se pudo completar la liberación. Revise la bandeja e intente nuevamente.',
    );
    expect(screen.queryByRole('checkbox', { name: 'Seleccionar operación 1001' })).toBeNull();
    expect(screen.getByText('Seleccionadas: 0/10')).toBeTruthy();
  });

  it('U4 · corte entre la carga y la liberación: el rechazo CORTE_HORARIO se informa por operación', async () => {
    const { usuario, http, vista } = await renderizar(bandeja([fila(1)]));
    await usuario.click(casilla(1001));
    await usuario.click(boton('Liberar seleccionadas'));
    await usuario.click(boton('Liberar'));

    http.expectOne(LIBERACIONES).flush({
      resumen: { total: 1, exitosas: 0, rechazadas: 1 },
      resultados: [
        resultado({
          resultado: 'RECHAZADA',
          estado: 'FIRMADA',
          estadoCargo: 'SIN_CARGO',
          codigoError: 'CORTE_HORARIO',
          mensaje: 'Después de las 16:00 no se liberan operaciones con fecha de curse de hoy',
        }),
      ],
    });
    vista.fixture.detectChanges();

    expect(
      screen.getByRole('dialog', { name: 'Resultado de la liberación' }).textContent,
    ).toContain(
      'Rechazada: Después de las 16:00 no se liberan operaciones con fecha de curse de hoy',
    );
    await usuario.click(boton('Aceptar'));
    http
      .expectOne(BANDEJA)
      .flush(bandeja([fila(1, { liberableAhora: false })], { corteHorario: true }));
  });

  it('error al cargar la bandeja: mensaje y Reintentar', async () => {
    const vista = await render(BandejaLiberacion, {
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(BANDEJA).flush({}, { status: 503, statusText: 'Unavailable' });
    vista.fixture.detectChanges();

    expect(screen.getByRole('alert').textContent).toContain('No se pudo cargar la bandeja');
    await userEvent.setup().click(boton('Reintentar'));
    http.expectOne(BANDEJA).flush(bandeja([]));
  });
});
