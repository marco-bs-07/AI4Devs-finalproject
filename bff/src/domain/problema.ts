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

/**
 * Rearma un problema recibido de un microservicio antes de reenviarlo al navegador: conserva status, codigo,
 * title, detail y errores[], y descarta `instance` (ruta interna) y cualquier otro campo interno.
 */
export function problemaReenviable(cuerpo: Problema): Problema {
  const errores = Array.isArray(cuerpo.errores)
    ? cuerpo.errores.map(({ campo, codigo }) => ({ campo, codigo }))
    : undefined;
  return problema(cuerpo.status, cuerpo.codigo, cuerpo.title, cuerpo.detail, errores);
}
