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

/** Fila de la bandeja de firma (spec HU-04). */
export interface OperacionBandeja {
  id: string;
  numero: number;
  cuentaCargo: string;
  nombreBeneficiario: string;
  bancoAbonoNombre: string;
  monto: number;
  fechaCurse: string;
  estado: string;
}

/** Resultado de una operación del lote (readme §4, LoteFirmaResponse). */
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

/** Puerto hacia ms-operaciones (inyectable en los tests). */
export interface OperacionesClient {
  registrar(contexto: ContextoInterno, cuerpo: RegistroOperacion): Promise<Operacion>;
  /** HU-04: el TOTP ya se validó en el BFF; aquí solo viajan los IDs. */
  firmar(contexto: ContextoInterno, operacionIds: string[]): Promise<RespuestaLoteFirma>;
  bandejaFirma(contexto: ContextoInterno): Promise<OperacionBandeja[]>;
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

const CAMPOS_BANDEJA: (keyof OperacionBandeja)[] = [
  'id',
  'numero',
  'cuentaCargo',
  'nombreBeneficiario',
  'bancoAbonoNombre',
  'monto',
  'fechaCurse',
  'estado',
];

const CAMPOS_RESULTADO: (keyof ResultadoFirma)[] = [
  'operacionId',
  'numero',
  'resultado',
  'estado',
  'grupo',
  'codigoError',
  'mensaje',
];

const RESULTADOS = new Set(['FIRMA_COMPLETA', 'FIRMA_PARCIAL', 'RECHAZADA']);

const solo = <T>(datos: Record<string, unknown>, campos: (keyof T)[]): T =>
  Object.fromEntries(campos.map((c) => [c, datos[c as string] ?? null])) as T;

const esObjeto = (v: unknown): v is Record<string, unknown> =>
  typeof v === 'object' && v !== null && !Array.isArray(v);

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
 * Llama con el JWT interno de usuario y el correlation-id (registro, HU-03; firma y bandeja, HU-04). Reenvía 400, 403 y 422 (RFC 7807, sin campos
 * internos). Un 401 del servicio es una falla de configuración: 503, para no mandar al usuario al login. El
 * timeout es mayor que el de los catálogos: ms-operaciones consulta en secuencia a tres servicios (spec HU-03).
 */
export function crearOperacionesClient(
  url: string,
  firmador: FirmadorJwtInterno,
  timeoutMs: number,
  correlationId: () => string | undefined = () => undefined,
): OperacionesClient {
  /** Llama a ms-operaciones; devuelve el estado y el cuerpo JSON (null si no lo hay). */
  const llamar = async (
    contexto: ContextoInterno,
    ruta: string,
    init: { method: string; body?: unknown },
  ): Promise<{ status: number; datos: unknown }> => {
    const cid = correlationId();
    let r: Response;
    try {
      r = await fetch(`${url}${ruta}`, {
        method: init.method,
        headers: {
          Accept: 'application/json',
          ...(init.body !== undefined ? { 'Content-Type': 'application/json' } : {}),
          Authorization: `Bearer ${firmador.deUsuario(contexto)}`,
          ...(cid ? { 'X-Correlation-Id': cid } : {}),
        },
        ...(init.body !== undefined ? { body: JSON.stringify(init.body) } : {}),
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch (e) {
      throw noDisponible(`sin respuesta (${(e as Error).name})`);
    }
    return { status: r.status, datos: (await r.json().catch(() => null)) as unknown };
  };

  /** Reenvía los 400, 403 y 422 con código (sin campos internos); todo lo demás es 503. */
  const fallar = (status: number, datos: unknown): never => {
    const p = datos as Problema | null;
    if ([400, 403, 422].includes(status) && typeof p?.codigo === 'string') {
      throw new ProblemaHttp(problemaReenviable({ ...p, status }));
    }
    throw noDisponible(`HTTP ${status} ${p?.codigo ?? ''}`.trim());
  };

  return {
    async registrar(contexto, cuerpo) {
      const { status, datos } = await llamar(contexto, '/operaciones', {
        method: 'POST',
        body: cuerpo,
      });
      if (status === 201) {
        if (!esObjeto(datos) || typeof datos.numero !== 'number' || typeof datos.id !== 'string') {
          throw noDisponible('HTTP 201 con un cuerpo fuera del contrato');
        }
        return solo<Operacion>(datos, CAMPOS);
      }
      return fallar(status, datos);
    },

    async firmar(contexto, operacionIds) {
      const { status, datos } = await llamar(contexto, '/operaciones/firmas', {
        method: 'POST',
        body: { operacionIds },
      });
      if (status === 200) {
        const resumen = esObjeto(datos) ? datos.resumen : null;
        const resultados = esObjeto(datos) ? datos.resultados : null;
        if (
          !esObjeto(resumen) ||
          !Array.isArray(resultados) ||
          !resultados.every(
            (r) =>
              esObjeto(r) &&
              typeof r.operacionId === 'string' &&
              RESULTADOS.has(r.resultado as string),
          )
        ) {
          throw noDisponible('HTTP 200 con un cuerpo fuera del contrato');
        }
        return {
          resumen: {
            total: Number(resumen.total),
            exitosas: Number(resumen.exitosas),
            rechazadas: Number(resumen.rechazadas),
          },
          resultados: (resultados as Record<string, unknown>[]).map((r) =>
            solo<ResultadoFirma>(r, CAMPOS_RESULTADO),
          ),
        };
      }
      return fallar(status, datos);
    },

    async bandejaFirma(contexto) {
      const { status, datos } = await llamar(contexto, '/operaciones/bandeja-firma', {
        method: 'GET',
      });
      if (status === 200) {
        if (!Array.isArray(datos) || !datos.every((o) => esObjeto(o) && typeof o.id === 'string')) {
          throw noDisponible('HTTP 200 con un cuerpo fuera del contrato');
        }
        return (datos as Record<string, unknown>[]).map((o) =>
          solo<OperacionBandeja>(o, CAMPOS_BANDEJA),
        );
      }
      return fallar(status, datos);
    },
  };
}
