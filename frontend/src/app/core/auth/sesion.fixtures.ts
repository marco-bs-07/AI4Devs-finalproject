import type { Funcionalidad, Sesion } from './sesion.model';

/** Sesiones de prueba con los datos de la semilla (solo para tests). */
export function sesionDe(
  nombre: string,
  razonSocial: string,
  funcionalidades: Funcionalidad[],
  tipo: 'DELEGADO' | 'APODERADO' = 'DELEGADO',
): Sesion {
  return {
    usuario: { id: 'a0000000-0000-0000-0000-000000000001', rut: '12345678-5', nombre },
    empresaActiva: {
      id: 'e0000000-0000-0000-0000-000000000001',
      rut: '76123456-0',
      razonSocial,
      tipo,
      funcionalidades,
    },
    empresas: [{ id: 'e0000000-0000-0000-0000-000000000001', rut: '76123456-0', razonSocial }],
  };
}

export const SESION_ANA = sesionDe('Ana Delegada', 'Inversiones Los Robles SpA', [
  'REGISTRAR',
  'LIBERAR',
  'CONSULTAR',
  'ANULAR',
]);
