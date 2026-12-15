/** Fila de GET /api/v1/operaciones/bandeja-firma (spec HU-04). */
export interface OperacionPorFirmar {
  id: string;
  numero: number;
  cuentaCargo: string;
  nombreBeneficiario: string;
  bancoAbonoNombre: string;
  monto: number;
  fechaCurse: string;
  estado: 'REGISTRADA' | 'FIRMA_PARCIAL';
}

/** Resultado por operación de POST /api/v1/operaciones/firmas (readme §4, LoteFirmaResponse). */
export interface ResultadoFirma {
  operacionId: string;
  numero: number | null;
  resultado: 'FIRMA_COMPLETA' | 'FIRMA_PARCIAL' | 'RECHAZADA';
  estado: string | null;
  grupo: string | null;
  codigoError: string | null;
  mensaje: string | null;
}

export interface RespuestaLoteFirma {
  resumen: { total: number; exitosas: number; rechazadas: number };
  resultados: ResultadoFirma[];
}
