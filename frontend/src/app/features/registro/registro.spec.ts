import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { render, screen, within } from '@testing-library/angular';
import userEvent from '@testing-library/user-event';
import { Router } from '@angular/router';
import { SesionService } from '../../core/auth/sesion.service';
import { Registro } from './registro';

/** T10: formulario de registro (spec HU-03, TAV-FE-03). */
const CUENTAS = [
  { numero: '0011223344', moneda: 'CLP' },
  { numero: '0011223345', moneda: 'CLP' },
  { numero: '0011223346', moneda: 'CLP' },
];
const BANCOS = [
  { codigo: '101', nombre: 'Banco Austral' },
  { codigo: '102', nombre: 'Banco Cordillera' },
];
const CALENDARIO = {
  hoy: '2026-12-14',
  fechaMinimaCurse: '2026-12-14',
  desde: '2026-12-14',
  hasta: '2026-12-29',
  feriados: [{ fecha: '2026-12-25', descripcion: 'Navidad' }],
};

async function renderizar(opciones: { catalogosFallan?: boolean } = {}) {
  await render(Registro, { providers: [provideHttpClient(), provideHttpClientTesting()] });
  const http = TestBed.inject(HttpTestingController);
  const usuario = userEvent.setup();
  if (opciones.catalogosFallan) {
    http.expectOne('/api/v1/catalogos/cuentas').flush(null, { status: 503, statusText: 'x' });
  } else {
    http.expectOne('/api/v1/catalogos/cuentas').flush(CUENTAS);
    http.expectOne('/api/v1/catalogos/bancos?servicio=LBTR').flush(BANCOS);
    http.expectOne('/api/v1/catalogos/feriados').flush(CALENDARIO);
  }
  return { http, usuario };
}

const boton = () => screen.getByRole('button', { name: 'Registrar' });

async function elegir(usuario: ReturnType<typeof userEvent.setup>, campo: string, opcion: string) {
  await usuario.click(screen.getByRole('combobox', { name: campo }));
  await usuario.click(await screen.findByRole('option', { name: opcion }));
}

async function completar(
  usuario: ReturnType<typeof userEvent.setup>,
  cambios: Partial<Record<string, string>> = {},
) {
  const v = {
    rut: '76543210-3',
    nombre: 'Servicios Andes SpA',
    cuentaAbono: '987654321',
    monto: '120000000',
    fecha: '15-12-2026',
    ...cambios,
  };
  await elegir(usuario, 'Cuenta cargo', '****3344 · CLP');
  await usuario.type(screen.getByLabelText('RUT beneficiario'), v.rut!);
  await usuario.type(screen.getByLabelText('Nombre beneficiario'), v.nombre!);
  await elegir(usuario, 'Banco abono', 'Banco Cordillera');
  await usuario.type(screen.getByLabelText('Cuenta abono'), v.cuentaAbono!);
  await usuario.type(screen.getByLabelText('Monto'), v.monto!);
  await usuario.type(screen.getByLabelText('Fecha de curse'), v.fecha!);
  await usuario.tab();
}

describe('Registro', () => {
  it('muestra el estado de carga hasta tener los catálogos', async () => {
    await render(Registro, { providers: [provideHttpClient(), provideHttpClientTesting()] });
    expect(screen.getByText('Cargando cuentas, bancos y calendario…')).toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it('las cuentas se muestran enmascaradas, incluida la bloqueada (la controla el core al liberar)', async () => {
    const { usuario } = await renderizar();
    await usuario.click(screen.getByRole('combobox', { name: 'Cuenta cargo' }));

    const opciones = await screen.findAllByRole('option');
    expect(opciones.map((o) => o.textContent?.trim())).toEqual([
      '****3344 · CLP',
      '****3345 · CLP',
      '****3346 · CLP',
    ]);
  });

  it('envío feliz: manda el cuerpo con monto entero y fecha yyyy-MM-dd, muestra el snackbar y limpia', async () => {
    const { http, usuario } = await renderizar();
    await completar(usuario);
    await usuario.type(screen.getByLabelText('Glosa (opcional)'), 'Pago proveedor');
    expect(screen.getByLabelText('Monto')).toHaveValue('120.000.000');
    expect(screen.getByLabelText('RUT beneficiario')).toHaveValue('76.543.210-3');
    expect(boton()).toBeEnabled();

    await usuario.click(boton());
    expect(boton()).toBeDisabled(); // envío en curso

    const req = http.expectOne('/api/v1/operaciones');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({
      cuentaCargo: '0011223344',
      rutBeneficiario: '76.543.210-3',
      nombreBeneficiario: 'Servicios Andes SpA',
      bancoAbonoCodigo: '102',
      cuentaAbono: '987654321',
      monto: 120000000,
      fechaCurse: '2026-12-15',
      glosa: 'Pago proveedor',
    });
    req.flush(
      { id: 'op-1', numero: 1000, ...req.request.body },
      { status: 201, statusText: 'Created' },
    );

    expect(await screen.findByText('Operación N° 1000 registrada')).toBeInTheDocument();
    expect(screen.getByLabelText('Monto')).toHaveValue('');
    expect(screen.getByLabelText('RUT beneficiario')).toHaveValue('');
    expect(screen.queryByText('Campo obligatorio')).not.toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it('con CONSULTAR, el aviso ofrece "Ver detalle" y lleva al detalle de la operación (HU-06)', async () => {
    const { http, usuario } = await renderizar();
    jest.spyOn(TestBed.inject(SesionService), 'tieneFuncionalidad').mockReturnValue(true);
    const navegar = jest.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    await completar(usuario);
    await usuario.click(boton());
    const req = http.expectOne('/api/v1/operaciones');
    req.flush(
      { id: 'op-1', numero: 1000, ...req.request.body },
      { status: 201, statusText: 'Created' },
    );

    await usuario.click(await screen.findByRole('button', { name: 'Ver detalle' }));

    expect(navegar).toHaveBeenCalledWith(['/consulta', 'op-1']);
  });

  it('sin CONSULTAR, el aviso solo ofrece "Cerrar"', async () => {
    const { http, usuario } = await renderizar();
    await completar(usuario);
    await usuario.click(boton());
    const req = http.expectOne('/api/v1/operaciones');
    req.flush(
      { id: 'op-1', numero: 1000, ...req.request.body },
      { status: 201, statusText: 'Created' },
    );

    expect(await screen.findByRole('button', { name: 'Cerrar' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ver detalle' })).not.toBeInTheDocument();
  });

  it('sin glosa no envía el campo', async () => {
    const { http, usuario } = await renderizar();
    await completar(usuario);
    await usuario.click(boton());
    expect(http.expectOne('/api/v1/operaciones').request.body).not.toHaveProperty('glosa');
  });

  it('monto 0 → "El monto mínimo es $1" y Registrar deshabilitado', async () => {
    const { usuario } = await renderizar();
    await completar(usuario, { monto: '0' });

    expect(await screen.findByText('El monto mínimo es $1')).toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it('RUT inválido → "RUT inválido" y Registrar deshabilitado', async () => {
    const { usuario } = await renderizar();
    await completar(usuario, { rut: '76.543.210-9' });

    expect(await screen.findByText('RUT inválido')).toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it.each([
    ['un sábado', '19-12-2026'],
    ['un feriado', '25-12-2026'],
    ['fuera de rango', '30-12-2026'],
  ])('fecha escrita a mano en %s → "Debe seleccionar una fecha hábil"', async (_caso, fecha) => {
    const { usuario } = await renderizar();
    await completar(usuario, { fecha });

    expect(await screen.findByText('Debe seleccionar una fecha hábil')).toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it('desde las 16:00 (fechaMinimaCurse = mañana) hoy ya no se puede elegir', async () => {
    await render(Registro, { providers: [provideHttpClient(), provideHttpClientTesting()] });
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/catalogos/cuentas').flush(CUENTAS);
    http.expectOne('/api/v1/catalogos/bancos?servicio=LBTR').flush(BANCOS);
    http
      .expectOne('/api/v1/catalogos/feriados')
      .flush({ ...CALENDARIO, fechaMinimaCurse: '2026-12-15' });
    const usuario = userEvent.setup();
    await completar(usuario, { fecha: '14-12-2026' });

    expect(await screen.findByText('Debe seleccionar una fecha hábil')).toBeInTheDocument();
  });

  it('un 400 con varios errores los asigna a cada campo', async () => {
    const { http, usuario } = await renderizar();
    await completar(usuario);
    await usuario.click(boton());

    http.expectOne('/api/v1/operaciones').flush(
      {
        codigo: 'SOLICITUD_INVALIDA',
        errores: [
          { campo: 'rutBeneficiario', codigo: 'RUT_INVALIDO' },
          { campo: 'fechaCurse', codigo: 'FECHA_NO_HABIL' },
        ],
      },
      { status: 400, statusText: 'Bad Request' },
    );

    expect(await screen.findByText('RUT inválido')).toBeInTheDocument();
    expect(screen.getByText('Debe seleccionar una fecha hábil')).toBeInTheDocument();
    expect(screen.getByRole('alert', { name: '' })).toHaveTextContent(
      'Revise los campos indicados.',
    );
    expect(boton()).toBeDisabled();
  });

  it.each([
    [
      422,
      'CUENTA_NO_PERTENECE',
      'La cuenta cargo no pertenece a la empresa activa.',
      [{ campo: 'cuentaCargo', codigo: 'CUENTA_NO_PERTENECE' }],
    ],
    [
      422,
      'CORTE_HORARIO',
      'Después de las 16:00 no se puede registrar con fecha de hoy. Elija el próximo día hábil.',
      [{ campo: 'fechaCurse', codigo: 'CORTE_HORARIO' }],
    ],
    [
      403,
      'SIN_FUNCIONALIDAD',
      'No tiene la funcionalidad para registrar en la empresa activa.',
      [],
    ],
    [
      503,
      'SERVICIO_NO_DISPONIBLE',
      'El servicio no está disponible. Intente nuevamente en unos minutos.',
      [],
    ],
    [500, 'ERROR_INTERNO', 'No fue posible registrar la operación. Intente nuevamente.', []],
  ])('un %i %s muestra un mensaje global (aria-live)', async (status, codigo, mensaje, errores) => {
    const { http, usuario } = await renderizar();
    await completar(usuario);
    await usuario.click(boton());

    http.expectOne('/api/v1/operaciones').flush({ codigo, errores }, { status, statusText: 'x' });

    const region = await screen.findByText(mensaje);
    expect(region.closest('[aria-live]')).not.toBeNull();
    expect(screen.queryByText(/Operación N°/)).not.toBeInTheDocument();
  });

  it('tras un 422 CORTE_HORARIO recarga el calendario: hoy deja de ser elegible', async () => {
    const { http, usuario } = await renderizar();
    await completar(usuario, { fecha: '14-12-2026' });
    await usuario.click(boton());

    http
      .expectOne('/api/v1/operaciones')
      .flush(
        { codigo: 'CORTE_HORARIO', errores: [{ campo: 'fechaCurse', codigo: 'CORTE_HORARIO' }] },
        { status: 422, statusText: 'x' },
      );
    http
      .expectOne('/api/v1/catalogos/feriados')
      .flush({ ...CALENDARIO, fechaMinimaCurse: '2026-12-15' });

    expect(
      await screen.findByText(
        'Después de las 16:00 no se puede registrar con fecha de hoy. Elija el próximo día hábil.',
      ),
    ).toBeInTheDocument();
    expect(boton()).toBeDisabled();

    // Volver a escribir hoy: ahora el validador local lo rechaza
    const fecha = screen.getByLabelText('Fecha de curse');
    await usuario.clear(fecha);
    await usuario.type(fecha, '14-12-2026');
    await usuario.tab();
    expect(await screen.findByText('Debe seleccionar una fecha hábil')).toBeInTheDocument();

    await usuario.clear(fecha);
    await usuario.type(fecha, '15-12-2026');
    await usuario.tab();
    expect(boton()).toBeEnabled();
  });

  it('un nombre pegado con un tabulador muestra "Contiene caracteres no permitidos"', async () => {
    const { usuario } = await renderizar();
    await completar(usuario, { nombre: 'X' });
    const nombre = screen.getByLabelText('Nombre beneficiario');
    await usuario.clear(nombre);
    await usuario.click(nombre);
    await usuario.paste('Servicios\tAndes');
    await usuario.tab();

    expect(await screen.findByText('Contiene caracteres no permitidos')).toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it('si fallan los catálogos se informa y no se puede enviar', async () => {
    await renderizar({ catalogosFallan: true });

    expect(
      await screen.findByText(/No fue posible cargar los datos del formulario/),
    ).toBeInTheDocument();
    expect(boton()).toBeDisabled();
  });

  it('el banco abono ofrece solo los bancos LBTR del catálogo', async () => {
    const { usuario } = await renderizar();
    await usuario.click(screen.getByRole('combobox', { name: 'Banco abono' }));
    const lista = await screen.findByRole('listbox');
    expect(
      within(lista)
        .getAllByRole('option')
        .map((o) => o.textContent?.trim()),
    ).toEqual(['Banco Austral', 'Banco Cordillera']);
  });
});
