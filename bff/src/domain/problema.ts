/** Error de la API en formato RFC 7807 (application/problem+json) con código de negocio (readme §4). */
export interface ErrorCampo {
  campo: string;
  codigo: string;
}

export interface Problema {
  type: string;
  title: string;
  status: number;
  detail?: string;
  codigo: string;
  errores?: ErrorCampo[];
}

export class ProblemaHttp extends Error {
  /** `causa`: detalle técnico solo para el log (nunca se envía al cliente). */
  constructor(
    public readonly problema: Problema,
    public readonly causa?: string,
  ) {
    super(problema.detail ?? problema.title);
  }
}

export function problema(
  status: number,
  codigo: string,
  title: string,
  detail?: string,
  errores?: ErrorCampo[],
): Problema {
  const slug = codigo.toLowerCase().replaceAll('_', '-');
  return {
    type: `https://bancoaustral.cl/errores/${slug}`,
    title,
    status,
    codigo,
    ...(detail ? { detail } : {}),
    ...(errores ? { errores } : {}),
  };
}
