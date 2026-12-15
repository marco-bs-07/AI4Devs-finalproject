import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { render, screen } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { BandejaFirma, describirResultado, formatearFecha, formatearMonto } from './bandeja-firma';
import type { OperacionPorFirmar, ResultadoFirma } from './firma.model';

const BANDEJA = '/api/v1/operaciones/bandeja-firma';
const FIRMAS = '/api/v1/operaciones/firmas';

const fila = (i: number, extra: Partial<OperacionPorFirmar> = {}): OperacionPorFirmar => ({
  id: `0f000000-0000-4000-8000-${String(i).padStart(12, '0')}`,
  numero: 1000 + i,
  cuentaCargo: '0011223344',
  nombreBeneficiario: `Beneficiario ${i}`,
  bancoAbonoNombre: 'Banco Cordillera',
  monto: 120_000_000,
  fechaCurse: '2026-12-15',
  estado: 'REGISTRADA',
  ...extra,
});

async function renderizar(operaciones: OperacionPorFirmar[]) {
  const vista = await render(BandejaFirma, {
    providers: [provideHttpClient(), provideHttpClientTesting()],
  });
  const http = TestBed.inject(HttpTestingController);
  http.expectOne(BANDEJA).flush(operaciones);
  vista.fixture.detectChanges();
  return { vista, http, usuario: userEvent.setup() };
}

const casilla = (numero: number) =>
  screen.getByRole('checkbox', { name: `Seleccionar operación ${numero}` });

describe('formato de la bandeja', () => {
  it('monto con separador de miles, fecha dd/mm/aaaa', () => {
    expect(formatearMonto(120_000_000)).toBe('$120.000.000');
    expect(formatearMonto(1)).toBe('$1');
    expect(formatearFecha('2026-12-15')).toBe('15/12/2026');
  });

  it('describe cada resultado como el wireframe', () => {
    const base: ResultadoFirma = {
      operacionId: 'x',
      numero: 1024,
      resultado: 'FIRMA_COMPLETA',
      estado: 'FIRMADA',
      grupo: 'Gerencia General',
      codigoError: null,
      mensaje: null,
    };
    expect(describirResultado(base)).toBe('Firmada (grupo "Gerencia General")');
    expect(describirResultado({ ...base, resultado: 'FIRMA_PARCIAL', grupo: 'Directorio' })).toBe(
      'Firma parcial (faltan firmas del grupo "Directorio")',
    );
    expect(
      describirResultado({
        ...base,
        resultado: 'RECHAZADA',
        grupo: null,
        codigoError: 'MONTO_EXCEDIDO',
        mensaje: 'El monto excede el límite de sus poderes',
      }),
    ).toBe('Rechazada: El monto excede el límite de sus poderes');
  });
});

describe('BandejaFirma (spec HU-04, T14 y T27)', () => {
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('muestra las operaciones con la cuenta enmascarada, el monto y el estado', async () => {
    await renderizar([fila(1), fila(2, { estado: 'FIRMA_PARCIAL', monto: 40_000_000 })]);

    expect(screen.getByRole('heading', { name: 'Operaciones por firmar' })).toBeTruthy();
    expect(screen.getByText('Seleccionadas: 0/10')).toBeTruthy();
    expect(screen.getAllByText('****3344')).toHaveLength(2);
    expect(screen.queryByText('0011223344')).toBeNull();
    expect(screen.getByText('$40.000.000')).toBeTruthy();
    expect(screen.getByText('Firma parcial')).toBeTruthy();
    expect(screen.getAllByText('15/12/2026')).toHaveLength(2);
    expect(
      (screen.getByRole('button', { name: 'Firmar seleccionadas' }) as HTMLButtonElement).disabled,
    ).toBe(true);
  });

  it('bandeja vacía: "No hay operaciones por firmar"', async () => {
    await renderizar([]);

    expect(screen.getByText('No hay operaciones por firmar')).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Firmar seleccionadas' })).toBeNull();
  });

  it('selecciona hasta 10; la undécima no se marca y aparece el aviso; desmarcar libera un cupo', async () => {
    const { usuario } = await renderizar(Array.from({ length: 11 }, (_, i) => fila(i + 1)));

    for (let i = 1; i <= 10; i++) {
      await usuario.click(casilla(1000 + i));
    }
    expect(screen.getByText('Seleccionadas: 10/10')).toBeTruthy();

    await usuario.click(casilla(1011));
    expect((casilla(1011) as HTMLInputElement).checked).toBe(false);
    expect(screen.getByText('Seleccionadas: 10/10')).toBeTruthy();
    expect(screen.getByRole('alert').textContent).toContain('Máximo 10 operaciones por lote');

    await usuario.click(casilla(1001));
    await usuario.click(casilla(1011));
    expect((casilla(1011) as HTMLInputElement).checked).toBe(true);
    expect(screen.getByText('Seleccionadas: 10/10')).toBeTruthy();
    expect(screen.queryByText('Máximo 10 operaciones por lote')).toBeNull();
  });

  it('firma feliz: pide la clave, envía los IDs seleccionados y muestra el resultado por operación', async () => {
    const { usuario, http, vista } = await renderizar([fila(1), fila(2), fila(3)]);
    await usuario.click(casilla(1001));
    await usuario.click(casilla(1003));
    await usuario.click(screen.getByRole('button', { name: 'Firmar seleccionadas' }));

    expect(screen.getByRole('dialog', { name: 'Ingrese su clave dinámica' })).toBeTruthy();
    const confirmar = () => screen.getByRole('button', { name: 'Confirmar' }) as HTMLButtonElement;
    await usuario.type(screen.getByLabelText('Clave dinámica'), '01234');
    expect(confirmar().disabled).toBe(true);
    await usuario.type(screen.getByLabelText('Clave dinámica'), '5');
    expect(confirmar().disabled).toBe(false);

    await usuario.click(confirmar());
    const peticion = http.expectOne(FIRMAS);
    expect(peticion.request.body).toEqual({
      operacionIds: [fila(1).id, fila(3).id],
      codigoTotp: '012345',
    });
    peticion.flush({
      resumen: { total: 2, exitosas: 1, rechazadas: 1 },
      resultados: [
        {
          operacionId: fila(1).id,
          numero: 1001,
          resultado: 'FIRMA_PARCIAL',
          estado: 'FIRMA_PARCIAL',
          grupo: 'Directorio',
          codigoError: null,
          mensaje: null,
        },
        {
          operacionId: fila(3).id,
          numero: 1003,
          resultado: 'RECHAZADA',
          estado: 'REGISTRADA',
          grupo: null,
          codigoError: 'MONTO_EXCEDIDO',
          mensaje: 'El monto excede el límite de sus poderes',
        },
      ],
    });
    vista.fixture.detectChanges();

    expect(screen.queryByRole('dialog', { name: 'Ingrese su clave dinámica' })).toBeNull();
    const resultado = screen.getByRole('dialog', { name: 'Resultado de la firma' });
    expect(resultado.textContent).toContain('Firma parcial (faltan firmas del grupo "Directorio")');
    expect(resultado.textContent).toContain('Rechazada: El monto excede el límite de sus poderes');

    // Aceptar recarga la bandeja y limpia la selección
    await usuario.click(screen.getByRole('button', { name: 'Aceptar' }));
    http.expectOne(BANDEJA).flush([fila(2)]);
    vista.fixture.detectChanges();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(screen.getByText('Seleccionadas: 0/10')).toBeTruthy();
  });

  it('401 TOTP_INVALIDO: el diálogo sigue abierto con "Clave dinámica inválida"', async () => {
    const { usuario, http, vista } = await renderizar([fila(1)]);
    await usuario.click(casilla(1001));
    await usuario.click(screen.getByRole('button', { name: 'Firmar seleccionadas' }));
    await usuario.type(screen.getByLabelText('Clave dinámica'), '000000');
    await usuario.click(screen.getByRole('button', { name: 'Confirmar' }));

    http
      .expectOne(FIRMAS)
      .flush(
        { codigo: 'TOTP_INVALIDO', detail: 'Clave dinámica inválida' },
        { status: 401, statusText: 'Unauthorized' },
      );
    vista.fixture.detectChanges();

    expect(screen.getByRole('dialog', { name: 'Ingrese su clave dinámica' })).toBeTruthy();
    expect(screen.getByRole('alert').textContent).toContain('Clave dinámica inválida');
    expect((screen.getByLabelText('Clave dinámica') as HTMLInputElement).value).toBe('');
  });

  it('Confirmar se deshabilita mientras la firma está en curso: un doble click envía una sola petición', async () => {
    const { usuario, http } = await renderizar([fila(1)]);
    await usuario.click(casilla(1001));
    await usuario.click(screen.getByRole('button', { name: 'Firmar seleccionadas' }));
    await usuario.type(screen.getByLabelText('Clave dinámica'), '123456');

    await usuario.dblClick(screen.getByRole('button', { name: 'Confirmar' }));

    expect((screen.getByRole('button', { name: 'Confirmar' }) as HTMLButtonElement).disabled).toBe(
      true,
    );
    const peticiones = http.match(FIRMAS);
    expect(peticiones).toHaveLength(1);
    peticiones[0]!.flush({ resumen: { total: 0, exitosas: 0, rechazadas: 0 }, resultados: [] });
  });

  it('la clave solo admite dígitos y Cancelar cierra el diálogo sin enviar', async () => {
    const { usuario, http } = await renderizar([fila(1)]);
    await usuario.click(casilla(1001));
    await usuario.click(screen.getByRole('button', { name: 'Firmar seleccionadas' }));

    await usuario.type(screen.getByLabelText('Clave dinámica'), '12a34b5678');
    expect((screen.getByLabelText('Clave dinámica') as HTMLInputElement).value).toBe('123456');

    await usuario.click(screen.getByRole('button', { name: 'Cancelar' }));
    expect(screen.queryByRole('dialog')).toBeNull();
    http.expectNone(FIRMAS);
  });

  it('error al cargar la bandeja: mensaje y Reintentar', async () => {
    const vista = await render(BandejaFirma, {
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(BANDEJA).flush({}, { status: 503, statusText: 'Unavailable' });
    vista.fixture.detectChanges();

    expect(screen.getByRole('alert').textContent).toContain('No se pudo cargar la bandeja');
    await userEvent.setup().click(screen.getByRole('button', { name: 'Reintentar' }));
    http.expectOne(BANDEJA).flush([]);
  });
});
