import { expect, test } from '@playwright/test';

/** T21 (HU-01): escenario feliz de Ana con los datos semilla. */
test('Ana inicia sesión, ve su menú perfilado y cierra sesión', async ({ page, context }) => {
  await page.goto('/');
  await expect(page).toHaveURL(/\/login$/);

  await page.getByLabel('RUT').fill('12.345.678-5');
  await page.getByLabel('Contraseña').fill('Austral2026!');
  await page.getByRole('button', { name: 'Ingresar' }).click();

  // Cabecera con el nombre y la empresa activa
  await expect(page.getByRole('heading', { name: 'Hola, Ana Delegada' })).toBeVisible();
  await expect(page.getByRole('banner').getByText('Inversiones Los Robles SpA')).toBeVisible();

  // Menú perfilado: Ana es delegada, no firma
  const menu = page.getByRole('navigation', { name: 'Menú principal' });
  await expect(menu.getByRole('link')).toHaveText(['Registrar', 'Liberar', 'Consultar']);

  // La cookie de sesión existe pero JavaScript no la ve (HttpOnly)
  const cookies = await context.cookies();
  const sesion = cookies.find((c) => c.name === 'TAV_SESSION');
  expect(sesion?.httpOnly).toBe(true);
  expect(sesion?.sameSite).toBe('Strict');
  expect(await page.evaluate(() => document.cookie)).not.toContain('TAV_SESSION');

  // Un recargo mantiene la sesión
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Hola, Ana Delegada' })).toBeVisible();

  // Una ruta sin la funcionalidad vuelve al inicio
  await page.goto('/firma');
  await expect(page).toHaveURL(/\/$/);

  await page.getByRole('button', { name: 'Cerrar sesión' }).click();
  await expect(page).toHaveURL(/\/login$/);
  expect((await context.cookies()).find((c) => c.name === 'TAV_SESSION')).toBeUndefined();
});

test('credenciales incorrectas muestran el mensaje genérico', async ({ page }) => {
  await page.goto('/login');
  await page.getByLabel('RUT').fill('12.345.678-5');
  await page.getByLabel('Contraseña').fill('incorrecta');
  await page.getByRole('button', { name: 'Ingresar' }).click();

  await expect(page.getByRole('alert')).toHaveText('RUT o contraseña incorrectos');
  await expect(page).toHaveURL(/\/login$/);
});

test('Elena (multiempresa) entra con Comercial Pacífico como delegada', async ({ page }) => {
  await page.goto('/login');
  await page.getByLabel('RUT').fill('18.765.432-7');
  await page.getByLabel('Contraseña').fill('Austral2026!');
  await page.getByRole('button', { name: 'Ingresar' }).click();

  // HU-02 mínima: empresa activa = la primera por razón social (Comercial Pacífico < Los Robles)
  await expect(page.getByRole('banner').getByText('Comercial Pacífico Ltda.')).toBeVisible();
  const menu = page.getByRole('navigation', { name: 'Menú principal' });
  await expect(menu.getByRole('link')).toHaveText(['Registrar', 'Consultar']);
});
