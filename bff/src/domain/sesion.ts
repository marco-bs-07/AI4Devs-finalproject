export type Funcionalidad = 'REGISTRAR' | 'FIRMAR' | 'LIBERAR' | 'ANULAR' | 'CONSULTAR';
export type TipoUsuario = 'DELEGADO' | 'APODERADO';

export interface EmpresaActiva {
  id: string;
  rut: string;
  razonSocial: string;
  tipo: TipoUsuario;
  funcionalidades: Funcionalidad[];
}

export interface Sesion {
  usuario: { id: string; rut: string; nombre: string };
  empresaActiva: EmpresaActiva;
  empresas: { id: string; rut: string; razonSocial: string }[];
}

/** Lo que viaja en la cookie: la sesión más el instante del login (tope absoluto de 8 h). */
export interface DatosSesion extends Sesion {
  inicioLogin: number; // segundos epoch
}
