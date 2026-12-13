export type EstadoServicio = 'UP' | 'DOWN';

/** Puerto para consultar la salud de un microservicio (inyectable en los tests). */
export type VerificarServicio = (urlBase: string) => Promise<EstadoServicio>;

export function crearVerificadorHttp(timeoutMs: number): VerificarServicio {
  return async (urlBase) => {
    try {
      const respuesta = await fetch(`${urlBase}/actuator/health`, {
        signal: AbortSignal.timeout(timeoutMs),
      });
      if (!respuesta.ok) return 'DOWN';
      const cuerpo = (await respuesta.json()) as { status?: string };
      return cuerpo.status === 'UP' ? 'UP' : 'DOWN';
    } catch {
      return 'DOWN';
    }
  };
}
