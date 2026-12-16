import { provideHttpClient } from '@angular/common/http';
import {
  HttpTestingController,
  type TestRequest,
  provideHttpClientTesting,
} from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { SesionService } from '../../core/auth/sesion.service';
import { RELOJ } from '../../shared/fechas/hoy-chile';
import { DetalleOperacion, describirUsuario, esAnulable } from './detalle-operacion';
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

describe('DetalleOperacion · anulación (spec HU-07)', () => {
  // 10:00 del 14-12-2026 en Chile
  const AHORA = new Date('2026-12-14T13:00:00Z');

  async function conSesion(datos: OperacionDetalle, funcionalidades: string[] = ['ANULAR']) {
    const vista = await render(DetalleOperacion, {
      inputs: { id: ID },
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: RELOJ, useValue: () => AHORA },
        {
          provide: SesionService,
          useValue: { tieneFuncionalidad: (f: string) => funcionalidades.includes(f) },
        },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(`/api/v1/operaciones/${ID}`).flush(datos);
    vista.fixture.detectChanges();
    return { vista, http, usuario: userEvent.setup() };
  }

  const boton = () => screen.queryByRole('button', { name: 'Anular operación' });
  const URL_ANULAR = `/api/v1/operaciones/${ID}/anulacion`;

  /** El diálogo informa el cierre después de su animación: se espera la petición sin consumir otras. */
  async function esperarPeticion(http: HttpTestingController, url: string): Promise<TestRequest> {
    let req: TestRequest | undefined;
    await waitFor(() => {
      const encontradas = http.match(url);
      expect(encontradas).toHaveLength(1);
      req = encontradas[0];
    });
    return req!;
  }
  const registrada = (extra: Partial<OperacionDetalle> = {}) =>
    detalle({ estado: 'REGISTRADA', grupoFirmaCompleta: null, firmas: [], ...extra });

  it.each([
    ['REGISTRADA', 'SIN_CARGO', '2026-12-14', true],
    ['FIRMA_PARCIAL', 'SIN_CARGO', '2026-12-29', true],
    ['FIRMADA', 'SIN_CARGO', '2026-12-15', true],
    ['FIRMADA', 'EN_PROCESO', '2026-12-14', false],
    ['LIBERADA', 'PENDIENTE', '2026-12-15', false],
    ['LIBERADA', 'APLICADO', '2026-12-14', false],
    ['RECHAZADA', 'RECHAZADO', '2026-12-14', false],
    ['ANULADA', 'SIN_CARGO', '2026-12-14', false],
    ['CADUCADA', 'SIN_CARGO', '2026-12-14', false],
    ['REGISTRADA', 'SIN_CARGO', '2026-12-13', false],
  ])(
    '%s / %s con fecha %s → botón visible: %s',
    async (estado, estadoCargo, fechaCurse, visible) => {
      await conSesion(detalle({ estado, estadoCargo, fechaCurse }));
      await screen.findByRole('heading', { name: 'Operación N° 1010' });
      expect(boton() !== null).toBe(visible);
    },
  );

  it('esAnulable compara la fecha de curse con hoy en Chile', () => {
    expect(esAnulable(registrada({ fechaCurse: '2026-12-14' }), '2026-12-14')).toBe(true);
    expect(esAnulable(registrada({ fechaCurse: '2026-12-13' }), '2026-12-14')).toBe(false);
  });

  it('E7: sin ANULAR no aparece el botón', async () => {
    await conSesion(registrada(), ['CONSULTAR']);
    await screen.findByRole('heading', { name: 'Operación N° 1010' });
    expect(boton()).not.toBeInTheDocument();
  });

  it('E10: el diálogo muestra el número, el beneficiario, el monto y el aviso; cancelar no llama a la API', async () => {
    const { http, usuario } = await conSesion(registrada());

    await usuario.click(boton()!);
    const dialogo = await screen.findByRole('dialog');
    expect(
      within(dialogo).getByRole('heading', { name: '¿Anular la operación N° 1010?' }),
    ).toBeInTheDocument();
    expect(within(dialogo).getByText('Servicios Andes SpA · $120.000.000')).toBeInTheDocument();
    expect(within(dialogo).getByText('Esta acción no se puede deshacer.')).toBeInTheDocument();
    expect(dialogo).toHaveAccessibleDescription('Esta acción no se puede deshacer.');

    await usuario.click(within(dialogo).getByRole('button', { name: 'Cancelar' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(boton()).toBeEnabled());
    http.expectNone(URL_ANULAR);
  });

  it('E10: Esc cierra el diálogo sin anular', async () => {
    const { http, usuario } = await conSesion(registrada());

    await usuario.click(boton()!);
    const dialogo = await screen.findByRole('dialog');
    // El overlay de CDK escucha keydown en el documento y compara keyCode (27)
    fireEvent.keyDown(dialogo, { key: 'Escape', code: 'Escape', keyCode: 27 });

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(boton()).toBeEnabled());
    http.expectNone(URL_ANULAR);
  });

  it('E10: un clic fuera del diálogo (en el fondo) cierra sin anular', async () => {
    const { http, usuario } = await conSesion(registrada());

    await usuario.click(boton()!);
    await screen.findByRole('dialog');
    const fondo = document.querySelector('.cdk-overlay-backdrop') as HTMLElement;
    fireEvent.click(fondo);

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(boton()).toBeEnabled());
    http.expectNone(URL_ANULAR);
  });

  it('E10: confirmar anula, avisa "Operación N° 1010 anulada" y recarga el detalle sin el botón', async () => {
    const { http, usuario, vista } = await conSesion(registrada());

    await usuario.click(boton()!);
    await usuario.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Anular' }),
    );

    const req = await esperarPeticion(http, URL_ANULAR);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toBeNull();
    expect(boton()).toBeDisabled(); // petición en curso
    req.flush({ id: ID, numero: 1010, estado: 'ANULADA', estadoCargo: 'SIN_CARGO' });

    expect(await screen.findByText('Operación N° 1010 anulada')).toBeInTheDocument();
    (await esperarPeticion(http, `/api/v1/operaciones/${ID}`)).flush(
      registrada({ estado: 'ANULADA' }),
    );
    vista.fixture.detectChanges();
    expect(await screen.findByText('Anulada')).toBeInTheDocument();
    expect(boton()).not.toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole('heading', { name: 'Operación N° 1010' })).toHaveFocus(),
    );
  });

  it('E10: un 409 ESTADO_INVALIDO muestra el motivo y recarga', async () => {
    const { http, usuario } = await conSesion(registrada());

    await usuario.click(boton()!);
    await usuario.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Anular' }),
    );
    (await esperarPeticion(http, URL_ANULAR)).flush(
      { codigo: 'ESTADO_INVALIDO', detail: 'La operación está Liberada y no se puede anular' },
      { status: 409, statusText: 'Conflict' },
    );

    expect(
      await screen.findByText('La operación está Liberada y no se puede anular'),
    ).toBeInTheDocument();
    await esperarPeticion(http, `/api/v1/operaciones/${ID}`);
  });

  it.each([403, 404, 503])('E10: un %i muestra el error genérico y no recarga', async (status) => {
    const { http, usuario } = await conSesion(registrada());

    await usuario.click(boton()!);
    await usuario.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Anular' }),
    );
    (await esperarPeticion(http, URL_ANULAR)).flush({ codigo: 'X' }, { status, statusText: 'x' });

    expect(
      await screen.findByText('No se pudo anular la operación. Intente nuevamente.'),
    ).toBeInTheDocument();
    await waitFor(() => expect(boton()).toBeEnabled());
    http.expectNone(`/api/v1/operaciones/${ID}`);
  });

  it('E10: un 401 no muestra mensajes (lo maneja el interceptor)', async () => {
    const { http, usuario } = await conSesion(registrada());

    await usuario.click(boton()!);
    await usuario.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Anular' }),
    );
    (await esperarPeticion(http, URL_ANULAR)).flush(
      { codigo: 'NO_AUTENTICADO' },
      { status: 401, statusText: 'x' },
    );

    await waitFor(() => expect(boton()).toBeEnabled());
    expect(screen.queryByText(/No se pudo anular/)).not.toBeInTheDocument();
  });

  it('el historial muestra la anulación y el motivo ESTADO_INVALIDO de una firma tardía', async () => {
    await conSesion(
      registrada({
        estado: 'ANULADA',
        historial: [
          {
            estadoAnterior: 'REGISTRADA',
            estadoNuevo: 'ANULADA',
            evento: 'ANULACION',
            usuario: ANA,
            detalle: null,
            ocurridoEn: '2026-12-14T09:05:00-03:00',
          },
          {
            estadoAnterior: 'ANULADA',
            estadoNuevo: 'ANULADA',
            evento: 'FIRMA_RECHAZADA',
            usuario: CARLA,
            detalle: 'ESTADO_INVALIDO',
            ocurridoEn: '2026-12-14T09:06:00-03:00',
          },
        ],
      }),
    );
    const historial = within(screen.getByRole('region', { name: 'Historial' })).getAllByRole(
      'listitem',
    );
    expect(historial[0]).toHaveTextContent('Anulación');
    expect(historial[0]).toHaveTextContent('Registrada → Anulada');
    expect(historial[0]).toHaveTextContent('Ana Delegada (12.345.678-5)');
    expect(historial[1]).toHaveTextContent('Estado no válido');
  });

  it('HU-08: el historial muestra la caducidad automática con "Cargo no ejecutado"', async () => {
    await conSesion(
      registrada({
        estado: 'CADUCADA',
        historial: [
          {
            estadoAnterior: 'LIBERADA',
            estadoNuevo: 'CADUCADA',
            evento: 'CADUCIDAD',
            usuario: null,
            detalle: 'CARGO_NO_EJECUTADO',
            ocurridoEn: '2026-12-14T23:30:00-03:00',
          },
        ],
      }),
    );
    const [evento] = within(screen.getByRole('region', { name: 'Historial' })).getAllByRole(
      'listitem',
    );
    expect(evento).toHaveTextContent('Caducidad');
    expect(evento).toHaveTextContent('Liberada → Caducada');
    expect(evento).toHaveTextContent('Proceso automático');
    expect(evento).toHaveTextContent('Cargo no ejecutado');
    expect(evento).toHaveTextContent('14/12/2026 23:30');
  });
});
