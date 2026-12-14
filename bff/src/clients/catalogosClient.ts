import { problema, problemaReenviable, ProblemaHttp, type Problema } from '../domain/problema';
import type { ContextoInterno, FirmadorJwtInterno } from '../seguridad/jwtInterno';

export interface FeriadoDeServicio {
  fecha: string;
  descripcion: string;
  tipo: string;
  irrenunciable: boolean;
}

export interface BancoDeServicio {
  codigo: string;
  nombre: string;
  rut: string;
  vigente: boolean;
  servicios: { servicio: string; habilitado: boolean }[];
}

/** Puerto hacia ms-feriados y ms-bancos (inyectable en los tests). */
export interface CatalogosClient {
  feriados(contexto: ContextoInterno, desde: string, hasta: string): Promise<FeriadoDeServicio[]>;
  bancos(contexto: ContextoInterno, servicio: 'LBTR' | 'TEF'): Promise<BancoDeServicio[]>;
}

const noDisponible = (servicio: string, causa: string) =>
  new ProblemaHttp(
    problema(
      503,
      'SERVICIO_NO_DISPONIBLE',
      'Servicio no disponible',
      'Intente nuevamente más tarde',
    ),
    `${servicio}: ${causa}`,
  );

/**
 * Llama con el JWT interno **de usuario** (el filtro de los servicios rechaza el de servicio). Reenvía los 400 y
 * 422 (RFC 7807). Un 401/403 del servicio es una falla de configuración (secretos distintos): 503, nunca se
 * reenvía, porque un 401 mandaría al usuario al login.
 */
export function crearCatalogosClient(
  urls: { feriados: string; bancos: string },
  firmador: FirmadorJwtInterno,
  timeoutMs: number,
  correlationId: () => string | undefined = () => undefined,
): CatalogosClient {
  const obtener = async <T>(
    servicio: string,
    url: string,
    contexto: ContextoInterno,
  ): Promise<T> => {
    const cid = correlationId();
    let r: Response;
    try {
      r = await fetch(url, {
        headers: {
          Accept: 'application/json',
          Authorization: `Bearer ${firmador.deUsuario(contexto)}`,
          ...(cid ? { 'X-Correlation-Id': cid } : {}),
        },
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch (e) {
      throw noDisponible(servicio, `sin respuesta (${(e as Error).name})`);
    }
    if (r.ok) {
      try {
        return (await r.json()) as T;
      } catch {
        throw noDisponible(servicio, `HTTP ${r.status} con cuerpo que no es JSON`);
      }
    }
    const cuerpo = (await r.json().catch(() => null)) as Problema | null;
    if ((r.status === 400 || r.status === 422) && cuerpo?.codigo) {
      throw new ProblemaHttp(problemaReenviable({ ...cuerpo, status: r.status }));
    }
    throw noDisponible(servicio, `HTTP ${r.status} ${cuerpo?.codigo ?? ''}`.trim());
  };

  return {
    feriados: (contexto, desde, hasta) =>
      obtener(
        'ms-feriados',
        `${urls.feriados}/feriados?${new URLSearchParams({ desde, hasta })}`,
        contexto,
      ),
    bancos: (contexto, servicio) =>
      obtener('ms-bancos', `${urls.bancos}/bancos?${new URLSearchParams({ servicio })}`, contexto),
  };
}
