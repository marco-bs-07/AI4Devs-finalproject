/** Saldo de una cuenta de la empresa activa (spec HU-05, decisión 2). */
export interface SaldoCuenta {
  cuenta: string;
  saldo: number;
  bloqueada: boolean;
}

/** Fila de la bandeja de liberación: `liberableAhora` es false para las de hoy desde las 16:00. */
export interface OperacionLiberable {
  id: string;
  numero: number;
  cuentaCargo: string;
  nombreBeneficiario: string;
  bancoAbonoNombre: string;
  monto: number;
  fechaCurse: string;
  liberableAhora: boolean;
}

/** GET /api/v1/operaciones/bandeja-liberacion: `saldos` es null si el core no respondió. */
export interface BandejaLiberacion {
  corteHorario: boolean;
  saldos: SaldoCuenta[] | null;
  operaciones: OperacionLiberable[];
}

/** Resultado por operación de POST /api/v1/operaciones/liberaciones (readme §4, LoteLiberacionResponse). */
export interface ResultadoLiberacion {
  operacionId: string;
  numero: number | null;
  resultado: 'LIBERADA' | 'RECHAZADA';
  estado: string | null;
  estadoCargo: string | null;
  fechaCurse: string | null;
  codigoError: string | null;
  mensaje: string | null;
}

export interface RespuestaLoteLiberacion {
  resumen: { total: number; exitosas: number; rechazadas: number };
  resultados: ResultadoLiberacion[];
}
