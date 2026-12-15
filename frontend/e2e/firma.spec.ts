import { expect, test } from '@playwright/test';
import { firmar, iniciarSesion, ultimaFechaHabil } from './soporte';

/**
 * T15 (HU-04): firma conjunta del grupo Directorio. Ana registra $120.000.000 (por la API del BFF), Carla firma
 * (firma parcial) y Diego completa (firmada, grupo "Directorio"). Cada uno usa la clave de su token virtual.
 * Se usa la última fecha hábil del rango para no depender del corte de las 16:00.
 */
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
