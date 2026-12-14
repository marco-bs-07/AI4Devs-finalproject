import { problema, problemaReenviable, ProblemaHttp, type Problema } from '../domain/problema';
import type { RegistroOperacion } from '../domain/registro';
import type { ContextoInterno, FirmadorJwtInterno } from '../seguridad/jwtInterno';

/** Operación tal como la devuelve ms-operaciones (readme §4, Operacion, más bancoAbonoNombre). */
export interface Operacion {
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
}

/** Puerto hacia ms-operaciones (inyectable en los tests). */
export interface OperacionesClient {
  registrar(contexto: ContextoInterno, cuerpo: RegistroOperacion): Promise<Operacion>;
}

const CAMPOS: (keyof Operacion)[] = [
  'id',
  'numero',
  'cuentaCargo',
  'rutBeneficiario',
  'nombreBeneficiario',
  'bancoAbonoCodigo',
  'bancoAbonoNombre',
  'cuentaAbono',
  'monto',
  'fechaCurse',
  'glosa',
  'estado',
  'estadoCargo',
  'creadoEn',
];

const noDisponible = (causa: string) =>
  new ProblemaHttp(
    problema(
      503,
      'SERVICIO_NO_DISPONIBLE',
      'Servicio no disponible',
      'Intente nuevamente más tarde',
    ),
    `ms-operaciones: ${causa}`,
  );

/**
 * Llama con el JWT interno de usuario y el correlation-id. Reenvía 400, 403 y 422 (RFC 7807, sin campos
 * internos). Un 401 del servicio es una falla de configuración: 503, para no mandar al usuario al login. El
 * timeout es mayor que el de los catálogos: ms-operaciones consulta en secuencia a tres servicios (spec HU-03).
 */
export function crearOperacionesClient(
  url: string,
  firmador: FirmadorJwtInterno,
  timeoutMs: number,
  correlationId: () => string | undefined = () => undefined,
): OperacionesClient {
  return {
    async registrar(contexto, cuerpo) {
      const cid = correlationId();
      let r: Response;
      try {
        r = await fetch(`${url}/operaciones`, {
          method: 'POST',
          headers: {
            Accept: 'application/json',
            'Content-Type': 'application/json',
            Authorization: `Bearer ${firmador.deUsuario(contexto)}`,
            ...(cid ? { 'X-Correlation-Id': cid } : {}),
          },
          body: JSON.stringify(cuerpo),
          signal: AbortSignal.timeout(timeoutMs),
        });
      } catch (e) {
        throw noDisponible(`sin respuesta (${(e as Error).name})`);
      }
      const datos = (await r.json().catch(() => null)) as Record<string, unknown> | null;
      if (r.status === 201) {
        if (!datos || typeof datos.numero !== 'number' || typeof datos.id !== 'string') {
          throw noDisponible('HTTP 201 con un cuerpo fuera del contrato');
        }
        return Object.fromEntries(CAMPOS.map((c) => [c, datos[c] ?? null])) as unknown as Operacion;
      }
      const p = datos as Problema | null;
      if ([400, 403, 422].includes(r.status) && typeof p?.codigo === 'string') {
        throw new ProblemaHttp(problemaReenviable({ ...p, status: r.status }));
      }
      throw noDisponible(`HTTP ${r.status} ${p?.codigo ?? ''}`.trim());
    },
  };
}
