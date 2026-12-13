import type { Funcionalidad } from '../auth/sesion.model';

export interface OpcionMenu {
  funcionalidad: Funcionalidad;
  etiqueta: string;
  ruta: string;
}

/** Menú perfilado: cada opción aparece solo con su funcionalidad en la empresa activa. */
export const OPCIONES_MENU: OpcionMenu[] = [
  { funcionalidad: 'REGISTRAR', etiqueta: 'Registrar', ruta: '/registro' },
  { funcionalidad: 'FIRMAR', etiqueta: 'Firmar', ruta: '/firma' },
  { funcionalidad: 'LIBERAR', etiqueta: 'Liberar', ruta: '/liberacion' },
  { funcionalidad: 'CONSULTAR', etiqueta: 'Consultar', ruta: '/consulta' },
];
