import { expect, test } from '@playwright/test';

/** T16 (HU-10): Carla (apoderada) abre el token virtual y ve su clave dinámica de 6 dígitos. */
test('Carla abre Token virtual y ve su clave dinámica', async ({ page }) => {
  await page.goto('/login');
  await page.getByLabel('RUT').fill('15.975.346-8');
  await page.getByLabel('Contraseña').fill('Austral2026!');
  await page.getByRole('button', { name: 'Ingresar' }).click();
  await expect(page.getByRole('heading', { name: 'Hola, Carla Apoderada' })).toBeVisible();

  await page
    .getByRole('navigation', { name: 'Menú principal' })
    .getByRole('link', { name: 'Token virtual' })
    .click();

  await expect(page).toHaveURL(/\/token-virtual$/);
  await expect(page.getByRole('heading', { name: 'Clave dinámica' })).toBeVisible();
  await expect(page.getByTestId('codigo')).toHaveText(/^\d{3} \d{3}$/);
  await expect(page.getByText(/^Se renueva en ([1-9]|[12]\d|30) s$/)).toBeVisible();
});
