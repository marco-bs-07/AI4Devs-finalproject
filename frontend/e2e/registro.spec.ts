import { type Page, expect, test } from '@playwright/test';

/**
 * T11 (HU-03): Ana registra una transferencia con los datos semilla. Usa la ÚLTIMA fecha hábil del rango
 * (hoy..hoy+15) para no depender del corte de las 16:00. Termina en el mensaje de éxito: la consulta es de HU-06.
 */
async function iniciarSesionComoAna(page: Page) {
  await page.goto('/login');
  await page.getByLabel('RUT').fill('12.345.678-5');
  await page.getByLabel('Contraseña').fill('Austral2026!');
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page.getByRole('heading', { name: 'Hola, Ana Delegada' })).toBeVisible();
}

/** Última fecha hábil del rango según el calendario del BFF, en formato dd-mm-aaaa. */
async function ultimaFechaHabil(page: Page): Promise<string> {
  const r = await page.request.get('/api/v1/catalogos/feriados');
  expect(r.ok()).toBe(true);
  const { fechaMinimaCurse, hasta, feriados } = (await r.json()) as {
    fechaMinimaCurse: string;
    hasta: string;
    feriados: { fecha: string }[];
  };
  const noHabiles = new Set(feriados.map((f) => f.fecha));
  const [a, m, d] = hasta.split('-').map(Number) as [number, number, number];
  for (let f = new Date(Date.UTC(a, m - 1, d)); ; f.setUTCDate(f.getUTCDate() - 1)) {
    const iso = f.toISOString().slice(0, 10);
    expect(iso >= fechaMinimaCurse).toBe(true);
    if (f.getUTCDay() !== 0 && f.getUTCDay() !== 6 && !noHabiles.has(iso)) {
      return `${iso.slice(8, 10)}-${iso.slice(5, 7)}-${iso.slice(0, 4)}`;
    }
  }
}

test('Ana registra una transferencia y ve "Operación N° … registrada"', async ({ page }) => {
  await iniciarSesionComoAna(page);
  await page
    .getByRole('navigation', { name: 'Menú principal' })
    .getByRole('link', { name: 'Registrar' })
    .click();
  await expect(page.getByRole('heading', { name: 'Registrar transferencia' })).toBeVisible();

  const fecha = await ultimaFechaHabil(page);
  const registrar = page.getByRole('button', { name: 'Registrar' });

  await page.getByRole('combobox', { name: 'Cuenta cargo' }).click();
  await page.getByRole('option', { name: '****3344 · CLP' }).click();
  await page.getByLabel('RUT beneficiario').fill('76543210-3');
  await page.getByLabel('Nombre beneficiario').fill('Servicios Andes SpA');
  await page.getByRole('combobox', { name: 'Banco abono' }).click();
  await page.getByRole('option', { name: 'Banco Cordillera' }).click();
  await page.getByLabel('Cuenta abono').fill('987654321');
  await page.getByLabel('Monto').pressSequentially('120000000');
  await expect(page.getByLabel('Monto')).toHaveValue('120.000.000');
  await page.getByLabel('Fecha de curse').fill(fecha);
  await page.getByLabel('Glosa (opcional)').fill('Pago proveedor E2E');
  await page.getByLabel('Glosa (opcional)').blur();
  await expect(page.getByLabel('RUT beneficiario')).toHaveValue('76.543.210-3');

  await expect(registrar).toBeEnabled();
  await registrar.click();

  await expect(page.getByText(/Operación N° \d{4,} registrada/)).toBeVisible();
  await expect(page.getByLabel('Monto')).toHaveValue('');
});

test('validaciones en línea: RUT inválido y monto 0 deshabilitan Registrar', async ({ page }) => {
  await iniciarSesionComoAna(page);
  await page.goto('/registro');

  await page.getByLabel('RUT beneficiario').fill('76.543.210-9');
  await page.getByLabel('Monto').pressSequentially('0');
  await page.getByLabel('Nombre beneficiario').click();

  await expect(page.getByText('RUT inválido')).toBeVisible();
  await expect(page.getByText('El monto mínimo es $1')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Registrar' })).toBeDisabled();
});

test('a 360 px el formulario no tiene scroll horizontal', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 780 });
  await iniciarSesionComoAna(page);
  await page.goto('/registro');
  await expect(page.getByRole('button', { name: 'Registrar' })).toBeVisible();

  const desborde = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(desborde).toBeLessThanOrEqual(0);
});
