import { type Browser, type Page, expect, test } from '@playwright/test';

/**
 * T15 (HU-04): firma conjunta del grupo Directorio. Ana registra $120.000.000 (por la API del BFF), Carla firma
 * (firma parcial) y Diego completa (firmada, grupo "Directorio"). Cada uno usa la clave de su token virtual.
 * Se usa la última fecha hábil del rango para no depender del corte de las 16:00.
 */
async function iniciarSesion(browser: Browser, rut: string, nombre: string): Promise<Page> {
  const page = await (await browser.newContext()).newPage();
  await page.goto('/login');
  await page.getByLabel('RUT').fill(rut);
  await page.getByLabel('Contraseña').fill('Austral2026!');
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page.getByRole('heading', { name: `Hola, ${nombre}` })).toBeVisible();
  return page;
}

/** Última fecha hábil del rango según el calendario del BFF (ISO). */
async function ultimaFechaHabil(page: Page): Promise<string> {
  const r = await page.request.get('/api/v1/catalogos/feriados');
  expect(r.ok()).toBe(true);
  const { hasta, feriados } = (await r.json()) as { hasta: string; feriados: { fecha: string }[] };
  const noHabiles = new Set(feriados.map((f) => f.fecha));
  const [a, m, d] = hasta.split('-').map(Number) as [number, number, number];
  for (let f = new Date(Date.UTC(a, m - 1, d)); ; f.setUTCDate(f.getUTCDate() - 1)) {
    const iso = f.toISOString().slice(0, 10);
    if (f.getUTCDay() !== 0 && f.getUTCDay() !== 6 && !noHabiles.has(iso)) return iso;
  }
}

/** Firma la operación con la clave vigente del token virtual del usuario y devuelve el diálogo de resultado. */
async function firmar(page: Page, numero: number) {
  await page
    .getByRole('navigation', { name: 'Menú principal' })
    .getByRole('link', { name: 'Firmar' })
    .click();
  await expect(page.getByRole('heading', { name: 'Operaciones por firmar' })).toBeVisible();
  await page.getByRole('checkbox', { name: `Seleccionar operación ${numero}` }).check();
  await expect(page.getByText('Seleccionadas: 1/10')).toBeVisible();
  await page.getByRole('button', { name: 'Firmar seleccionadas' }).click();

  const dialogo = page.getByRole('dialog', { name: 'Ingrese su clave dinámica' });
  const ingresarClave = async () => {
    const token = await page.request.get('/api/v1/token-virtual');
    expect(token.ok()).toBe(true);
    const clave = (await token.json()) as { codigo: string; segundosRestantes: number };
    await dialogo.getByLabel('Clave dinámica').fill(clave.codigo);
    // Se espera la respuesta de la firma en vez de un tiempo fijo: el resultado no depende de la latencia del BFF
    const [respuesta] = await Promise.all([
      page.waitForResponse(
        (r) => r.url().endsWith('/api/v1/operaciones/firmas') && r.request().method() === 'POST',
      ),
      dialogo.getByRole('button', { name: 'Confirmar' }).click(),
    ]);
    return { status: respuesta.status(), restantes: clave.segundosRestantes };
  };
  const primera = await ingresarClave();
  // Antirreplay (RN-15): si la clave de este paso ya se usó (otra corrida del E2E en los mismos 30 s), el BFF
  // responde 401 TOTP_INVALIDO y el diálogo sigue abierto: se espera a la clave siguiente y se reintenta una vez.
  if (primera.status === 401) {
    await expect(dialogo.getByRole('alert').filter({ hasText: 'Clave dinámica inválida' })).toBeVisible();
    await page.waitForTimeout((primera.restantes + 1) * 1_000);
    expect((await ingresarClave()).status).toBe(200);
  } else {
    expect(primera.status).toBe(200);
  }

  const resultado = page.getByRole('dialog', { name: 'Resultado de la firma' });
  await expect(resultado).toBeVisible();
  return resultado;
}

test.setTimeout(120_000);

test('Carla y Diego firman en conjunto una operación de $120.000.000 (grupo Directorio)', async ({
  browser,
}) => {
  const ana = await iniciarSesion(browser, '12.345.678-5', 'Ana Delegada');
  const registro = await ana.request.post('/api/v1/operaciones', {
    data: {
      cuentaCargo: '0011223344',
      rutBeneficiario: '76543210-3',
      nombreBeneficiario: 'Servicios Andes SpA',
      bancoAbonoCodigo: '102',
      cuentaAbono: '987654321',
      monto: 120_000_000,
      fechaCurse: await ultimaFechaHabil(ana),
      glosa: 'Firma conjunta E2E',
    },
  });
  expect(registro.status()).toBe(201);
  const { numero } = (await registro.json()) as { numero: number };

  const carla = await iniciarSesion(browser, '15.975.346-8', 'Carla Apoderada');
  const resultadoCarla = await firmar(carla, numero);
  await expect(resultadoCarla).toContainText(String(numero));
  await expect(resultadoCarla).toContainText(
    'Firma parcial (faltan firmas del grupo "Directorio")',
  );
  await resultadoCarla.getByRole('button', { name: 'Aceptar' }).click();
  // Ya la firmó: sale de su bandeja (decisión 2)
  await expect(
    carla.getByRole('checkbox', { name: `Seleccionar operación ${numero}` }),
  ).toHaveCount(0);

  const diego = await iniciarSesion(browser, '16.482.937-5', 'Diego Apoderado');
  const resultadoDiego = await firmar(diego, numero);
  await expect(resultadoDiego).toContainText('Firmada (grupo "Directorio")');
});
