import { type Page, expect, test } from '@playwright/test';
import { firmar, hoyHabilAntesDelCorte, iniciarSesion, ultimaFechaHabil } from './soporte';

/**
 * T17 (HU-05): flujo completo registro → firma → liberación. Ana registra $120.000.000 en la cuenta 0011223344,
 * Carla y Diego firman (grupo Directorio) y Ana la libera desde la bandeja de liberación.
 * Dos ramas según la hora real (decisión técnica T4):
 * - día hábil antes de las 15:50: fecha de curse hoy → "Liberada (cargo aplicado)" y el saldo de ****3344 baja
 *   exactamente $120.000.000 en el encabezado (se compara la diferencia, no el valor absoluto);
 * - en otro momento: la última fecha hábil del rango → "Liberada (cargo programado para el dd/mm)" y el saldo no
 *   cambia.
 */
const MONTO = 120_000_000;

async function abrirBandejaLiberacion(page: Page) {
  await page
    .getByRole('navigation', { name: 'Menú principal' })
    .getByRole('link', { name: 'Liberar' })
    .click();
  await expect(page.getByRole('heading', { name: 'Operaciones por liberar' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Saldos disponibles' })).toBeVisible();
}

/** Saldo de ****3344 tal como lo muestra el encabezado ("$2.000.000.000" → 2000000000). */
async function saldo3344(page: Page): Promise<number> {
  const linea = page
    .getByRole('region', { name: 'Saldos disponibles' })
    .getByRole('listitem')
    .filter({ hasText: '****3344' });
  await expect(linea).toBeVisible();
  const texto = (await linea.textContent()) ?? '';
  const monto = /\$([\d.]+)/.exec(texto)?.[1];
  expect(monto).toBeDefined();
  return Number(monto!.replace(/\./g, ''));
}

test.setTimeout(150_000);

test('Ana libera una operación de $120.000.000 firmada por Carla y Diego', async ({ browser }) => {
  const ana = await iniciarSesion(browser, '12.345.678-5', 'Ana Delegada');
  const hoy = await hoyHabilAntesDelCorte(ana);
  const fechaCurse = hoy ?? (await ultimaFechaHabil(ana));
  test.info().annotations.push({
    type: 'rama',
    description: hoy ? `cargo inmediato (fecha ${hoy})` : `cargo programado (fecha ${fechaCurse})`,
  });

  const registro = await ana.request.post('/api/v1/operaciones', {
    data: {
      cuentaCargo: '0011223344',
      rutBeneficiario: '76543210-3',
      nombreBeneficiario: 'Servicios Andes SpA',
      bancoAbonoCodigo: '102',
      cuentaAbono: '987654321',
      monto: MONTO,
      fechaCurse,
      glosa: 'Liberación E2E',
    },
  });
  expect(registro.status()).toBe(201);
  const { numero } = (await registro.json()) as { numero: number };

  const carla = await iniciarSesion(browser, '15.975.346-8', 'Carla Apoderada');
  await expect(await firmar(carla, numero)).toContainText('Firma parcial');
  const diego = await iniciarSesion(browser, '16.482.937-5', 'Diego Apoderado');
  await expect(await firmar(diego, numero)).toContainText('Firmada (grupo "Directorio")');

  await abrirBandejaLiberacion(ana);
  const saldoAntes = await saldo3344(ana);
  await ana.getByRole('checkbox', { name: `Seleccionar operación ${numero}` }).check();
  await expect(ana.getByText('Seleccionadas: 1/10')).toBeVisible();
  await ana.getByRole('button', { name: 'Liberar seleccionadas' }).click();

  const confirmacion = ana.getByRole('dialog', { name: 'Confirmar liberación' });
  await expect(confirmacion).toContainText('Va a liberar 1 operación por un total de $120.000.000');
  const [respuesta] = await Promise.all([
    ana.waitForResponse(
      (r) =>
        r.url().endsWith('/api/v1/operaciones/liberaciones') && r.request().method() === 'POST',
    ),
    confirmacion.getByRole('button', { name: 'Liberar' }).click(),
  ]);
  expect(respuesta.status()).toBe(200);

  const resultado = ana.getByRole('dialog', { name: 'Resultado de la liberación' });
  await expect(resultado).toContainText(String(numero));
  if (hoy) {
    await expect(resultado).toContainText('Liberada (cargo aplicado)');
  } else {
    const [, mes, dia] = fechaCurse.split('-');
    await expect(resultado).toContainText(`Liberada (cargo programado para el ${dia}/${mes})`);
  }

  // Aceptar recarga la bandeja: la operación ya no está y el saldo refleja el cargo (o no cambia)
  await resultado.getByRole('button', { name: 'Aceptar' }).click();
  await expect(ana.getByRole('checkbox', { name: `Seleccionar operación ${numero}` })).toHaveCount(
    0,
  );
  expect(await saldo3344(ana)).toBe(hoy ? saldoAntes - MONTO : saldoAntes);
});
