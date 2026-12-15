import { type Browser, type Page, expect } from '@playwright/test';

/** Helpers comunes de los E2E de firma (HU-04) y liberación (HU-05). */

export async function iniciarSesion(browser: Browser, rut: string, nombre: string): Promise<Page> {
  const page = await (await browser.newContext()).newPage();
  await page.goto('/login');
  await page.getByLabel('RUT').fill(rut);
  await page.getByLabel('Contraseña').fill('Austral2026!');
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page.getByRole('heading', { name: `Hola, ${nombre}` })).toBeVisible();
  return page;
}

/** Última fecha hábil del rango según el calendario del BFF (ISO). */
export async function ultimaFechaHabil(page: Page): Promise<string> {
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
export async function firmar(page: Page, numero: number) {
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
  // Antirreplay (RN-15): si la clave de este paso ya se usó (otro E2E que firma con el mismo usuario en paralelo, u
  // otra corrida en los mismos 30 s), el BFF responde 401 TOTP_INVALIDO y el diálogo sigue abierto: se espera a la
  // clave siguiente y se reintenta. Con dos tests en paralelo los dos esperan al mismo paso; por eso hay varios
  // intentos y no uno solo.
  for (let intento = 1; ; intento++) {
    const { status, restantes } = await ingresarClave();
    if (status === 200) break;
    expect(status).toBe(401);
    expect(intento).toBeLessThan(4);
    await expect(
      dialogo.getByRole('alert').filter({ hasText: 'Clave dinámica inválida' }),
    ).toBeVisible();
    await page.waitForTimeout((restantes + 1) * 1_000);
  }

  const resultado = page.getByRole('dialog', { name: 'Resultado de la firma' });
  await expect(resultado).toBeVisible();
  return resultado;
}

/**
 * Hoy en Chile (ISO) si es hábil y faltan al menos 10 minutos para el corte de las 16:00 (tiempo para registrar,
 * firmar y liberar); si no, null. El stack no tiene reloj inyectable: el E2E de la liberación elige su rama según la
 * hora real (spec HU-05, decisión técnica T4).
 */
export async function hoyHabilAntesDelCorte(page: Page): Promise<string | null> {
  const partes = Object.fromEntries(
    new Intl.DateTimeFormat('en-CA', {
      timeZone: 'America/Santiago',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    })
      .formatToParts(new Date())
      .map((p) => [p.type, p.value]),
  ) as Record<string, string>;
  const hoy = `${partes['year']}-${partes['month']}-${partes['day']}`;
  const minutos = Number(partes['hour']) * 60 + Number(partes['minute']);
  if (minutos >= 15 * 60 + 50) return null;

  const r = await page.request.get('/api/v1/catalogos/feriados');
  expect(r.ok()).toBe(true);
  const { feriados } = (await r.json()) as { feriados: { fecha: string }[] };
  const dia = new Date(`${hoy}T12:00:00Z`).getUTCDay();
  const habil = dia !== 0 && dia !== 6 && !feriados.some((f) => f.fecha === hoy);
  return habil ? hoy : null;
}
