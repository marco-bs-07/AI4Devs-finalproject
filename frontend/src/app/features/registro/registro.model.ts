/** Contratos del BFF usados por la pantalla de registro (readme §4, spec HU-03). */
export interface CuentaCatalogo {
  numero: string;
  moneda: string;
}

export interface BancoCatalogo {
  codigo: string;
  nombre: string;
}

export interface CalendarioCatalogo {
  hoy: string;
  fechaMinimaCurse: string;
  desde: string;
  hasta: string;
  feriados: { fecha: string; descripcion: string }[];
}

export interface RegistroOperacionRequest {
  cuentaCargo: string;
  rutBeneficiario: string;
  nombreBeneficiario: string;
  bancoAbonoCodigo: string;
  cuentaAbono: string;
  monto: number;
  fechaCurse: string;
  glosa?: string;
}

export interface OperacionRegistrada extends RegistroOperacionRequest {
  id: string;
  numero: number;
  bancoAbonoNombre: string;
  estado: string;
  estadoCargo: string;
  creadoEn: string;
}

export interface Catalogos {
  cuentas: CuentaCatalogo[];
  bancos: BancoCatalogo[];
  calendario: CalendarioCatalogo;
}
