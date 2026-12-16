import { expect, test } from '@playwright/test';
import { iniciarSesion, ultimaFechaHabil } from './soporte';

/**
 * HU-07 (E1, E10): Ana registra su propia operación por la UI y la anula desde el detalle. No firma, para no
 * competir por el TOTP con los specs de firma y liberación, y navega por el id de la respuesta del registro (no por
 * la primera fila del listado), para no depender de otras operaciones.
 */
test('Ana anula una operación REGISTRADA desde el detalle y la ve Anulada en el historial', async ({
  browser,
}) => {
  const page = await iniciarSesion(browser, '12.345.678-5', 'Ana Delegada');
  await page.goto('/registro');
  await expect(page.getByRole('heading', { name: 'Registrar transferencia' })).toBeVisible();

  const iso = await ultimaFechaHabil(page);
  await page.getByRole('combobox', { name: 'Cuenta cargo' }).click();
  await page.getByRole('option', { name: '****3344 · CLP' }).click();
  await page.getByLabel('RUT beneficiario').fill('76543210-3');
  await page.getByLabel('Nombre beneficiario').fill('Servicios Andes SpA');
  await page.getByRole('combobox', { name: 'Banco abono' }).click();
  await page.getByRole('option', { name: 'Banco Cordillera' }).click();
  await page.getByLabel('Cuenta abono').fill('987654321');
  await page.getByLabel('Monto').pressSequentially('5000000');
  await page
    .getByLabel('Fecha de curse')
    .fill(`${iso.slice(8, 10)}-${iso.slice(5, 7)}-${iso.slice(0, 4)}`);
  await page.getByLabel('Glosa (opcional)').fill('Anulación E2E');
  await page.getByLabel('Glosa (opcional)').blur();

  const [registro] = await Promise.all([
    page.waitForResponse(
      (r) => r.url().endsWith('/api/v1/operaciones') && r.request().method() === 'POST',
    ),
    page.getByRole('button', { name: 'Registrar' }).click(),
  ]);
  expect(registro.status()).toBe(201);
  const { id, numero } = (await registro.json()) as { id: string; numero: number };

  await page.goto(`/consulta/${id}`);
  await expect(page.getByRole('heading', { name: `Operación N° ${numero}` })).toBeVisible();

  // Cancelar no cambia nada
  await page.getByRole('button', { name: 'Anular operación' }).click();
  const dialogo = page.getByRole('dialog', { name: `¿Anular la operación N° ${numero}?` });
  await expect(dialogo).toBeVisible();
  await expect(dialogo.getByText('Servicios Andes SpA · $5.000.000')).toBeVisible();
  await expect(dialogo.getByText('Esta acción no se puede deshacer.')).toBeVisible();
  await dialogo.getByRole('button', { name: 'Cancelar' }).click();
  await expect(dialogo).toBeHidden();
  await expect(page.getByText('Registrada', { exact: true }).first()).toBeVisible();
  await expect(page.getByRole('button', { name: 'Anular operación' })).toBeEnabled();

  // Confirmar anula
  await page.getByRole('button', { name: 'Anular operación' }).click();
  await dialogo.getByRole('button', { name: 'Anular' }).click();

  await expect(page.getByText(`Operación N° ${numero} anulada`)).toBeVisible();
  await expect(page.getByText('Anulada', { exact: true }).first()).toBeVisible();
  await expect(page.getByRole('button', { name: 'Anular operación' })).toBeHidden();
  const historial = page.getByRole('region', { name: 'Historial' }).getByRole('listitem');
  await expect(historial.last()).toContainText('Anulación');
  await expect(historial.last()).toContainText('Registrada → Anulada');
  await expect(historial.last()).toContainText('Ana Delegada (12.345.678-5)');
});
