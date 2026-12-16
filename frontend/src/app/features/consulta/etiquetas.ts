/** Textos de UI de los códigos de la consulta (spec HU-06). Un código desconocido se muestra tal cual. */
const ESTADOS: Record<string, string> = {
  REGISTRADA: 'Registrada',
  FIRMA_PARCIAL: 'Firma parcial',
  FIRMADA: 'Firmada',
  LIBERADA: 'Liberada',
  RECHAZADA: 'Rechazada',
  ANULADA: 'Anulada',
  CADUCADA: 'Caducada',
};

/** EN_PROCESO es un cargo indeterminado (decisión de HU-05). */
const ESTADOS_CARGO: Record<string, string> = {
  SIN_CARGO: 'Sin cargo',
  PENDIENTE: 'Cargo programado',
  EN_PROCESO: 'Cargo en verificación',
  APLICADO: 'Cargo aplicado',
  RECHAZADO: 'Cargo rechazado',
  REVERSADO: 'Cargo reversado',
};

const EVENTOS: Record<string, string> = {
  REGISTRO: 'Registro',
  FIRMA: 'Firma',
  FIRMA_RECHAZADA: 'Firma rechazada',
  LIBERACION: 'Liberación',
  CARGO_PROGRAMADO: 'Cargo programado',
  RECHAZO_CORE: 'Rechazo del core',
  ANULACION: 'Anulación',
  CADUCIDAD: 'Caducidad',
};

/** Motivos de rechazo del core y de la firma, y el detalle de los eventos. */
const MOTIVOS: Record<string, string> = {
  SALDO_INSUFICIENTE: 'Saldo insuficiente',
  CUENTA_BLOQUEADA: 'Cuenta bloqueada',
  TIMEOUT_CORE: 'Sin respuesta del core',
  SIN_PODERES: 'Sin poderes en la cuenta',
  MONTO_EXCEDIDO: 'Monto excedido para sus poderes',
  FIRMA_DUPLICADA: 'Firma duplicada',
  CARGO_PENDIENTE: 'Cargo programado',
  /** HU-07: una firma sobre una operación ya anulada queda en el historial con este detalle. */
  ESTADO_INVALIDO: 'Estado no válido',
  /** HU-08: una LIBERADA con el cargo programado sin ejecutar caduca a las 23:30 con este detalle. */
  CARGO_NO_EJECUTADO: 'Cargo no ejecutado',
};

const texto = (tabla: Record<string, string>) => (codigo: string | null | undefined) =>
  codigo ? (tabla[codigo] ?? codigo) : '';

export const nombreEstado = texto(ESTADOS);
export const nombreEstadoCargo = texto(ESTADOS_CARGO);
export const nombreEvento = texto(EVENTOS);
export const nombreMotivo = texto(MOTIVOS);

/** "2026-12-14T09:02:00-03:00" → "14/12/2026 09:02" (la hora ya viene en Chile). */
export function formatearFechaHora(iso: string | null | undefined): string {
  const m = iso ? /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(iso) : null;
  return m ? `${m[3]}/${m[2]}/${m[1]} ${m[4]}:${m[5]}` : '';
}
