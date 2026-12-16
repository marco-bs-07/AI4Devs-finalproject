import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { render, screen, within } from '@testing-library/angular';
import { DetalleOperacion, describirUsuario } from './detalle-operacion';
import type { OperacionDetalle } from './consulta.model';

const ID = '0e000000-0000-4000-8000-000000000001';
const ANA = { id: 'a-1', rut: '12345678-5', nombre: 'Ana Delegada' };
const CARLA = { id: 'a-3', rut: '15975346-8', nombre: 'Carla Apoderada' };
const DIEGO = { id: 'a-4', rut: '16482937-5', nombre: 'Diego Apoderado' };

const detalle = (extra: Partial<OperacionDetalle> = {}): OperacionDetalle => ({
  id: ID,
  numero: 1010,
  cuentaCargo: '0011223344',
  rutBeneficiario: '76543210-3',
  nombreBeneficiario: 'Servicios Andes SpA',
  bancoAbonoCodigo: '102',
  bancoAbonoNombre: 'Banco Cordillera',
  cuentaAbono: '987654321',
  monto: 120_000_000,
  fechaCurse: '2026-12-14',
  glosa: 'Pago proveedor',
  estado: 'FIRMADA',
  estadoCargo: 'SIN_CARGO',
  creadoEn: '2026-12-14T09:00:00-03:00',
  grupoFirmaCompleta: 'Directorio',
  motivoRechazo: null,
  usuarioRegistro: ANA,
  usuarioLiberacion: null,
  liberadaEn: null,
  firmas: [
    {
      usuario: DIEGO,
      rutFirmante: DIEGO.rut,
      resultado: 'PARCIAL',
      grupoCompletado: null,
      firmadoEn: '2026-12-14T09:01:00-03:00',
    },
    {
      usuario: CARLA,
      rutFirmante: CARLA.rut,
      resultado: 'COMPLETA',
      grupoCompletado: 'Directorio',
      firmadoEn: '2026-12-14T09:02:00-03:00',
    },
  ],
  historial: [
    {
      estadoAnterior: null,
      estadoNuevo: 'REGISTRADA',
      evento: 'REGISTRO',
      usuario: ANA,
      detalle: null,
      ocurridoEn: '2026-12-14T09:00:00-03:00',
    },
    {
      estadoAnterior: 'REGISTRADA',
      estadoNuevo: 'FIRMA_PARCIAL',
      evento: 'FIRMA',
      usuario: DIEGO,
      detalle: null,
      ocurridoEn: '2026-12-14T09:01:00-03:00',
    },
    {
      estadoAnterior: 'FIRMA_PARCIAL',
      estadoNuevo: 'FIRMA_PARCIAL',
      evento: 'FIRMA_RECHAZADA',
      usuario: { id: 'a-5', rut: '18765432-7', nombre: 'Elena Apoderada' },
      detalle: 'MONTO_EXCEDIDO',
      ocurridoEn: '2026-12-14T09:01:30-03:00',
    },
    {
      estadoAnterior: 'FIRMA_PARCIAL',
      estadoNuevo: 'FIRMADA',
      evento: 'FIRMA',
      usuario: CARLA,
      detalle: 'Grupo Directorio',
      ocurridoEn: '2026-12-14T09:02:00-03:00',
    },
  ],
  ...extra,
});

async function renderizar(datos: OperacionDetalle | { status: number }) {
  const vista = await render(DetalleOperacion, {
    inputs: { id: ID },
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
  });
  const http = TestBed.inject(HttpTestingController);
  const req = http.expectOne(`/api/v1/operaciones/${ID}`);
  if ('status' in datos && !('id' in datos)) {
    req.flush({ codigo: 'X' }, { status: datos.status, statusText: 'x' });
  } else {
    req.flush(datos);
  }
  vista.fixture.detectChanges();
  return { vista, http };
}

describe('describirUsuario', () => {
  it('nombre y RUT; sin nombre, el RUT; sin nada, "Usuario no disponible"; sin usuario, proceso automático', () => {
    expect(describirUsuario(CARLA)).toBe('Carla Apoderada (15.975.346-8)');
    expect(describirUsuario({ id: 'x', rut: '15975346-8', nombre: null })).toBe('15.975.346-8');
    expect(describirUsuario({ id: 'x', rut: null, nombre: null })).toBe('Usuario no disponible');
    expect(describirUsuario(null)).toBe('Proceso automático');
  });
});

describe('DetalleOperacion (spec HU-06)', () => {
  it('E5: muestra los datos con las cuentas completas, las dos firmas y el grupo Directorio', async () => {
    await renderizar(detalle());

    expect(await screen.findByRole('heading', { name: 'Operación N° 1010' })).toBeInTheDocument();
    expect(screen.getByText('0011223344')).toBeInTheDocument();
    expect(screen.getByText('987654321')).toBeInTheDocument();
    expect(screen.getByText('Servicios Andes SpA (76.543.210-3)')).toBeInTheDocument();
    expect(screen.getByText('Firma completada con el grupo "Directorio"')).toBeInTheDocument();
    const firmas = within(screen.getByRole('region', { name: 'Firmas' })).getAllByRole('row');
    expect(firmas).toHaveLength(3);
    expect(firmas[1]).toHaveTextContent('Diego Apoderado (16.482.937-5)');
    expect(firmas[2]).toHaveTextContent('Carla Apoderada (15.975.346-8)');
    expect(firmas[2]).toHaveTextContent('Directorio');
    expect(firmas[2]).toHaveTextContent('14/12/2026 09:02');
    expect(
      screen.getByText(/Ana Delegada \(12\.345\.678-5\) · 14\/12\/2026 09:00/),
    ).toBeInTheDocument();
  });

  it('E5/D3: el historial en orden, con la firma rechazada y quién hizo cada paso', async () => {
    await renderizar(detalle());

    const pasos = within(screen.getByRole('region', { name: 'Historial' })).getAllByRole(
      'listitem',
    );
    const campos = (p: HTMLElement) =>
      Array.from(p.children).map((c) => c.textContent?.replace(/\s+/g, ' ').trim());
    expect(pasos.map(campos)).toEqual([
      ['14/12/2026 09:00', 'Registro', 'Registrada', 'Ana Delegada (12.345.678-5)'],
      ['14/12/2026 09:01', 'Firma', 'Registrada → Firma parcial', 'Diego Apoderado (16.482.937-5)'],
      [
        '14/12/2026 09:01',
        'Firma rechazada',
        'Firma parcial',
        'Elena Apoderada (18.765.432-7)',
        'Monto excedido para sus poderes',
      ],
      [
        '14/12/2026 09:02',
        'Firma',
        'Firma parcial → Firmada',
        'Carla Apoderada (15.975.346-8)',
        'Grupo Directorio',
      ],
    ]);
  });

  it('E8: rechazada por el core muestra el estado del cargo, el motivo y quién intentó liberarla', async () => {
    await renderizar(
      detalle({
        estado: 'RECHAZADA',
        estadoCargo: 'RECHAZADO',
        motivoRechazo: 'SALDO_INSUFICIENTE',
        usuarioLiberacion: ANA,
        liberadaEn: '2026-12-14T10:30:00-03:00',
      }),
    );

    expect(await screen.findByText('Rechazada')).toBeInTheDocument();
    expect(screen.getByText('Cargo rechazado')).toBeInTheDocument();
    expect(screen.getByText('Motivo: Saldo insuficiente')).toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Liberación' })).toHaveTextContent(
      'Intento de liberación por Ana Delegada (12.345.678-5) · 14/12/2026 10:30',
    );
  });

  it('E9: cargo programado y cargo en verificación', async () => {
    await renderizar(
      detalle({
        estado: 'LIBERADA',
        estadoCargo: 'PENDIENTE',
        usuarioLiberacion: CARLA,
        liberadaEn: '2026-12-14T17:00:00-03:00',
      }),
    );
    expect(await screen.findByText('Cargo programado')).toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Liberación' })).toHaveTextContent(
      'Liberada por Carla Apoderada',
    );
  });

  it('E9: un cargo EN_PROCESO se muestra como "Cargo en verificación"', async () => {
    await renderizar(
      detalle({ estado: 'RECHAZADA', estadoCargo: 'EN_PROCESO', motivoRechazo: 'TIMEOUT_CORE' }),
    );
    expect(await screen.findByText('Cargo en verificación')).toBeInTheDocument();
    expect(screen.getByText('Motivo: Sin respuesta del core')).toBeInTheDocument();
  });

  it('E9: FIRMADA con cargo EN_PROCESO (cargo inconsistente) es un intento de liberación, no "Liberada"', async () => {
    await renderizar(
      detalle({
        estado: 'FIRMADA',
        estadoCargo: 'EN_PROCESO',
        usuarioLiberacion: ANA,
        liberadaEn: '2026-12-14T10:30:00-03:00',
      }),
    );
    expect(await screen.findByText('Cargo en verificación')).toBeInTheDocument();
    const liberacion = screen.getByRole('region', { name: 'Liberación' });
    expect(liberacion).toHaveTextContent('Intento de liberación por Ana Delegada');
    expect(liberacion).not.toHaveTextContent('Liberada por');
  });

  it('sin nombres (ms-usuarios caído) muestra el RUT de la firma o "Usuario no disponible"', async () => {
    await renderizar(
      detalle({
        usuarioRegistro: { id: 'a-1', rut: null, nombre: null },
        firmas: [
          {
            usuario: { id: 'a-3', rut: '15975346-8', nombre: null },
            rutFirmante: '15975346-8',
            resultado: 'COMPLETA',
            grupoCompletado: 'Directorio',
            firmadoEn: '2026-12-14T09:02:00-03:00',
          },
        ],
        historial: [],
      }),
    );

    expect(
      await screen.findByText(/Usuario no disponible · 14\/12\/2026 09:00/),
    ).toBeInTheDocument();
    expect(
      within(screen.getByRole('region', { name: 'Firmas' })).getByText('15.975.346-8'),
    ).toBeInTheDocument();
    expect(screen.getByText('Sin eventos registrados')).toBeInTheDocument();
  });

  it('E6: 404 muestra "Operación no encontrada" y el enlace al listado', async () => {
    await renderizar({ status: 404 });

    expect(
      await screen.findByRole('heading', { name: 'Operación no encontrada' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '← Volver al listado' })).toHaveAttribute(
      'href',
      '/consulta',
    );
  });

  it('otro error muestra Reintentar', async () => {
    const { http } = await renderizar({ status: 503 });

    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo cargar la operación');
    screen.getByRole('button', { name: 'Reintentar' }).click();
    http.expectOne(`/api/v1/operaciones/${ID}`).flush(detalle());
    expect(await screen.findByRole('heading', { name: 'Operación N° 1010' })).toBeInTheDocument();
  });

  it('si el reintento responde 404 muestra "Operación no encontrada"', async () => {
    const { http } = await renderizar({ status: 503 });

    (await screen.findByRole('button', { name: 'Reintentar' })).click();
    http
      .expectOne(`/api/v1/operaciones/${ID}`)
      .flush({ codigo: 'OPERACION_NO_ENCONTRADA' }, { status: 404, statusText: 'x' });
    expect(
      await screen.findByRole('heading', { name: 'Operación no encontrada' }),
    ).toBeInTheDocument();
  });

  it('volver conserva los filtros del listado de origen', async () => {
    history.replaceState({ filtros: { estado: 'FIRMADA', pagina: 2 } }, '');
    await renderizar(detalle());

    expect(screen.getByRole('link', { name: '← Volver al listado' })).toHaveAttribute(
      'href',
      '/consulta?estado=FIRMADA&pagina=2',
    );
    history.replaceState(null, '');
  });
});
