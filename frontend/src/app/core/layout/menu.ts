import type { Funcionalidad, Sesion } from '../auth/sesion.model';

export interface OpcionMenu {
  etiqueta: string;
  ruta: string;
  /** La opción aparece solo si se cumple, con la empresa activa de la sesión. */
  visible: (empresa: Sesion['empresaActiva']) => boolean;
}

const con =
  (funcionalidad: Funcionalidad): OpcionMenu['visible'] =>
  (empresa) =>
    empresa.funcionalidades.includes(funcionalidad);

/**
 * Menú perfilado por la empresa activa: cada operación aparece con su funcionalidad, y el token virtual
 * solo para los apoderados (HU-10, decisión 2).
 */
export const OPCIONES_MENU: OpcionMenu[] = [
  { etiqueta: 'Registrar', ruta: '/registro', visible: con('REGISTRAR') },
  { etiqueta: 'Firmar', ruta: '/firma', visible: con('FIRMAR') },
  { etiqueta: 'Liberar', ruta: '/liberacion', visible: con('LIBERAR') },
  { etiqueta: 'Consultar', ruta: '/consulta', visible: con('CONSULTAR') },
  { etiqueta: 'Token virtual', ruta: '/token-virtual', visible: (e) => e.tipo === 'APODERADO' },
];
