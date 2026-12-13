export type Funcionalidad = 'REGISTRAR' | 'FIRMAR' | 'LIBERAR' | 'ANULAR' | 'CONSULTAR';

/** Respuesta de POST /api/v1/auth/login y GET /api/v1/sesion (spec HU-01). */
export interface Sesion {
  usuario: { id: string; rut: string; nombre: string };
  empresaActiva: {
    id: string;
    rut: string;
    razonSocial: string;
    tipo: 'DELEGADO' | 'APODERADO';
    funcionalidades: Funcionalidad[];
  };
  empresas: { id: string; rut: string; razonSocial: string }[];
}
