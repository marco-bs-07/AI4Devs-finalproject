/** Estados de negocio de una operación (readme §4, EstadoOperacion). */
export const ESTADOS = [
  'REGISTRADA',
  'FIRMA_PARCIAL',
  'FIRMADA',
  'LIBERADA',
  'RECHAZADA',
  'ANULADA',
  'CADUCADA',
] as const;
export type EstadoOperacion = (typeof ESTADOS)[number];

/** Fila del listado (spec HU-06). Las cuentas van completas: la consulta no enmascara (decisión D4). */
export interface OperacionResumen {
  id: string;
  numero: number;
  cuentaCargo: string;
  nombreBeneficiario: string;
  bancoAbonoNombre: string;
  monto: number;
  fechaCurse: string;
  estado: string;
  estadoCargo: string;
}

/** GET /api/v1/operaciones: `pagina` desde 0. */
export interface PaginaOperaciones {
  contenido: OperacionResumen[];
  pagina: number;
  tamano: number;
  totalElementos: number;
  totalPaginas: number;
}

/** Filtro del listado tal como viaja en la query string. */
export interface FiltroConsulta {
  estado?: EstadoOperacion;
  desde?: string;
  hasta?: string;
  pagina?: number;
  tamano?: number;
}

/** Quién hizo un paso (D2): rut y nombre en null si ms-usuarios no respondió. */
export interface UsuarioRef {
  id: string;
  rut: string | null;
  nombre: string | null;
}

export interface FirmaDetalle {
  usuario: UsuarioRef;
  rutFirmante: string;
  resultado: 'PARCIAL' | 'COMPLETA';
  grupoCompletado: string | null;
  firmadoEn: string;
}

export interface EventoHistorial {
  estadoAnterior: string | null;
  estadoNuevo: string;
  evento: string;
  usuario: UsuarioRef | null;
  detalle: string | null;
  ocurridoEn: string;
}

/** GET /api/v1/operaciones/:id (spec HU-06). */
export interface OperacionDetalle {
  id: string;
  numero: number;
  cuentaCargo: string;
  rutBeneficiario: string;
  nombreBeneficiario: string;
  bancoAbonoCodigo: string;
  bancoAbonoNombre: string;
  cuentaAbono: string;
  monto: number;
  fechaCurse: string;
  glosa: string | null;
  estado: string;
  estadoCargo: string;
  creadoEn: string;
  grupoFirmaCompleta: string | null;
  motivoRechazo: string | null;
  usuarioRegistro: UsuarioRef;
  usuarioLiberacion: UsuarioRef | null;
  liberadaEn: string | null;
  firmas: FirmaDetalle[];
  historial: EventoHistorial[];
}

/** Respuesta de la anulación (HU-07): la operación con el estado ANULADA. */
export interface OperacionAnulada {
  id: string;
  numero: number;
  estado: string;
  estadoCargo: string;
}
