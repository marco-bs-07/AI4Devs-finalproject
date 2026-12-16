import { problema, problemaReenviable, ProblemaHttp, type Problema } from '../domain/problema';
import type { DetalleServicio, FiltroConsulta } from '../domain/consulta';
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

/** Resultado de una operación del lote de liberación (readme §4, LoteLiberacionResponse; spec HU-05). */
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

/** Saldo de una cuenta de la empresa activa en el encabezado de la bandeja (spec HU-05, decisión 2). */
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

/** Bandeja de liberación (spec HU-05): `saldos` es null si el core no respondió. */
export interface BandejaLiberacion {
  corteHorario: boolean;
  saldos: SaldoCuenta[] | null;
  operaciones: OperacionLiberable[];
}

/** Fila del listado de la consulta (spec HU-06). */
export interface OperacionResumen {
  id: string;
  numero: number;
  cuentaCargo: string;
  nombreBeneficiario: string;
  bancoAbonoNombre: string;
  monto: number;
  fechaCurse: string;
  estado: string;
  estadoCargo: string;
}

/** Página del listado (spec HU-06): `pagina` desde 0. */
export interface PaginaOperaciones {
  contenido: OperacionResumen[];
  pagina: number;
  tamano: number;
  totalElementos: number;
  totalPaginas: number;
}

/** Puerto hacia ms-operaciones (inyectable en los tests). */
export interface OperacionesClient {
  registrar(contexto: ContextoInterno, cuerpo: RegistroOperacion): Promise<Operacion>;
  /** HU-04: el TOTP ya se validó en el BFF; aquí solo viajan los IDs. */
  firmar(contexto: ContextoInterno, operacionIds: string[]): Promise<RespuestaLoteFirma>;
  bandejaFirma(contexto: ContextoInterno): Promise<OperacionBandeja[]>;
  /** HU-05: sin TOTP (RN-15). Usa su propio timeout, más largo: el servicio llama al core por cada operación. */
  liberar(contexto: ContextoInterno, operacionIds: string[]): Promise<RespuestaLoteLiberacion>;
  bandejaLiberacion(contexto: ContextoInterno): Promise<BandejaLiberacion>;
  /** HU-06: los parámetros ya se validaron; solo viajan los conocidos. */
  listar(contexto: ContextoInterno, filtro: FiltroConsulta): Promise<PaginaOperaciones>;
  /** HU-06: 404 OPERACION_NO_ENCONTRADA si no existe o es de otra empresa. */
  detalle(contexto: ContextoInterno, id: string): Promise<DetalleServicio>;
  /** HU-07: sin cuerpo. Reenvía 403, 404 OPERACION_NO_ENCONTRADA y 409 ESTADO_INVALIDO con su detail. */
  anular(contexto: ContextoInterno, id: string): Promise<Operacion>;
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

const CAMPOS_RESULTADO_LIBERACION: (keyof ResultadoLiberacion)[] = [
  'operacionId',
  'numero',
  'resultado',
  'estado',
  'estadoCargo',
  'fechaCurse',
  'codigoError',
  'mensaje',
];

const RESULTADOS_LIBERACION = new Set(['LIBERADA', 'RECHAZADA']);

const CAMPOS_LIBERABLE: (keyof OperacionLiberable)[] = [
  'id',
  'numero',
  'cuentaCargo',
  'nombreBeneficiario',
  'bancoAbonoNombre',
  'monto',
  'fechaCurse',
  'liberableAhora',
];

const CAMPOS_SALDO: (keyof SaldoCuenta)[] = ['cuenta', 'saldo', 'bloqueada'];

const CAMPOS_RESUMEN: (keyof OperacionResumen)[] = [
  'id',
  'numero',
  'cuentaCargo',
  'nombreBeneficiario',
  'bancoAbonoNombre',
  'monto',
  'fechaCurse',
  'estado',
  'estadoCargo',
];

const CAMPOS_DETALLE = [
  ...CAMPOS,
  'grupoFirmaCompleta',
  'motivoRechazo',
  'usuarioRegistroId',
  'usuarioLiberacionId',
  'liberadaEn',
] as const;

const CAMPOS_FIRMA = [
  'usuarioId',
  'rutFirmante',
  'resultado',
  'grupoCompletado',
  'firmadoEn',
] as const;

const CAMPOS_EVENTO = [
  'estadoAnterior',
  'estadoNuevo',
  'evento',
  'usuarioId',
  'detalle',
  'ocurridoEn',
] as const;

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
 * timeout es mayor que el de los catálogos: ms-operaciones consulta en secuencia a tres servicios (spec HU-03). La
 * liberación tiene el suyo (`timeoutLiberacionMs`, 20 s): el servicio corta el lote a los 8 s, pero la operación en
 * curso puede sumar el cargo y la reversa en el core (spec HU-05, T1).
 */
export function crearOperacionesClient(
  url: string,
  firmador: FirmadorJwtInterno,
  timeoutMs: number,
  correlationId: () => string | undefined = () => undefined,
  timeoutLiberacionMs: number = timeoutMs,
): OperacionesClient {
  /** Llama a ms-operaciones; devuelve el estado y el cuerpo JSON (null si no lo hay). */
  const llamar = async (
    contexto: ContextoInterno,
    ruta: string,
    init: { method: string; body?: unknown; timeoutMs?: number },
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
        signal: AbortSignal.timeout(init.timeoutMs ?? timeoutMs),
      });
    } catch (e) {
      throw noDisponible(`sin respuesta (${(e as Error).name})`);
    }
    return { status: r.status, datos: (await r.json().catch(() => null)) as unknown };
  };

  /** Valida el resumen y los resultados de un lote (firma o liberación) y deja solo los campos del contrato. */
  const lote = <R>(datos: unknown, resultadosValidos: Set<string>, campos: (keyof R)[]) => {
    const resumen = esObjeto(datos) ? datos.resumen : null;
    const resultados = esObjeto(datos) ? datos.resultados : null;
    if (
      !esObjeto(resumen) ||
      !Array.isArray(resultados) ||
      !resultados.every(
        (r) =>
          esObjeto(r) &&
          typeof r.operacionId === 'string' &&
          resultadosValidos.has(r.resultado as string),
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
      resultados: (resultados as Record<string, unknown>[]).map((r) => solo<R>(r, campos)),
    };
  };

  /** Reenvía los 400, 403 y 422 con código (sin campos internos); todo lo demás es 503. */
  const fallar = (status: number, datos: unknown): never => {
    const p = datos as Problema | null;
    if ([400, 403, 422].includes(status) && typeof p?.codigo === 'string') {
      throw new ProblemaHttp(problemaReenviable({ ...p, status }));
    }
    throw noDisponible(`HTTP ${status} ${p?.codigo ?? ''}`.trim());
  };

  /** Como `fallar`, más el 404 OPERACION_NO_ENCONTRADA (detalle, HU-06; anulación, HU-07). */
  const fallarConsulta = (status: number, datos: unknown): never => {
    const p = datos as Problema | null;
    if (status === 404 && p?.codigo === 'OPERACION_NO_ENCONTRADA') {
      throw new ProblemaHttp(problemaReenviable({ ...p, status: 404 }));
    }
    return fallar(status, datos);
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
      if (status === 200) return lote<ResultadoFirma>(datos, RESULTADOS, CAMPOS_RESULTADO);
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

    async liberar(contexto, operacionIds) {
      const { status, datos } = await llamar(contexto, '/operaciones/liberaciones', {
        method: 'POST',
        body: { operacionIds },
        timeoutMs: timeoutLiberacionMs,
      });
      if (status === 200) {
        return lote<ResultadoLiberacion>(datos, RESULTADOS_LIBERACION, CAMPOS_RESULTADO_LIBERACION);
      }
      return fallar(status, datos);
    },

    async bandejaLiberacion(contexto) {
      const { status, datos } = await llamar(contexto, '/operaciones/bandeja-liberacion', {
        method: 'GET',
      });
      if (status === 200) {
        const operaciones = esObjeto(datos) ? datos.operaciones : null;
        const saldos = esObjeto(datos) ? datos.saldos : undefined;
        if (
          !esObjeto(datos) ||
          typeof datos.corteHorario !== 'boolean' ||
          !Array.isArray(operaciones) ||
          !operaciones.every(
            (o) => esObjeto(o) && typeof o.id === 'string' && typeof o.liberableAhora === 'boolean',
          ) ||
          !(
            saldos === null ||
            (Array.isArray(saldos) &&
              saldos.every(
                (s) =>
                  esObjeto(s) &&
                  typeof s.cuenta === 'string' &&
                  typeof s.saldo === 'number' &&
                  typeof s.bloqueada === 'boolean',
              ))
          )
        ) {
          throw noDisponible('HTTP 200 con un cuerpo fuera del contrato');
        }
        return {
          corteHorario: datos.corteHorario,
          saldos:
            saldos === null
              ? null
              : (saldos as Record<string, unknown>[]).map((s) =>
                  solo<SaldoCuenta>(s, CAMPOS_SALDO),
                ),
          operaciones: (operaciones as Record<string, unknown>[]).map((o) =>
            solo<OperacionLiberable>(o, CAMPOS_LIBERABLE),
          ),
        };
      }
      return fallar(status, datos);
    },

    async listar(contexto, filtro) {
      const query = new URLSearchParams(filtro as Record<string, string>).toString();
      const { status, datos } = await llamar(contexto, `/operaciones${query ? `?${query}` : ''}`, {
        method: 'GET',
      });
      if (status === 200) {
        const contenido = esObjeto(datos) ? datos.contenido : null;
        if (
          !esObjeto(datos) ||
          !Array.isArray(contenido) ||
          !contenido.every((o) => esObjeto(o) && typeof o.id === 'string') ||
          typeof datos.totalElementos !== 'number'
        ) {
          throw noDisponible('HTTP 200 con un cuerpo fuera del contrato');
        }
        return {
          contenido: (contenido as Record<string, unknown>[]).map((o) =>
            solo<OperacionResumen>(o, CAMPOS_RESUMEN),
          ),
          pagina: Number(datos.pagina),
          tamano: Number(datos.tamano),
          totalElementos: datos.totalElementos,
          totalPaginas: Number(datos.totalPaginas),
        };
      }
      return fallar(status, datos);
    },

    async detalle(contexto, id) {
      const { status, datos } = await llamar(contexto, `/operaciones/${encodeURIComponent(id)}`, {
        method: 'GET',
      });
      if (status === 200) {
        if (
          !esObjeto(datos) ||
          typeof datos.id !== 'string' ||
          typeof datos.usuarioRegistroId !== 'string' ||
          !Array.isArray(datos.firmas) ||
          !Array.isArray(datos.historial) ||
          !datos.firmas.every((f) => esObjeto(f) && typeof f.usuarioId === 'string') ||
          !datos.historial.every((e) => esObjeto(e))
        ) {
          throw noDisponible('HTTP 200 con un cuerpo fuera del contrato');
        }
        const base = solo<Record<string, unknown>>(datos, [...CAMPOS_DETALLE]);
        return {
          ...base,
          firmas: (datos.firmas as Record<string, unknown>[]).map((f) =>
            solo<Record<string, unknown>>(f, [...CAMPOS_FIRMA]),
          ),
          historial: (datos.historial as Record<string, unknown>[]).map((e) =>
            solo<Record<string, unknown>>(e, [...CAMPOS_EVENTO]),
          ),
        } as DetalleServicio;
      }
      return fallarConsulta(status, datos);
    },

    async anular(contexto, id) {
      const { status, datos } = await llamar(
        contexto,
        `/operaciones/${encodeURIComponent(id)}/anulacion`,
        { method: 'POST' },
      );
      if (status === 200) {
        if (
          !esObjeto(datos) ||
          typeof datos.id !== 'string' ||
          typeof datos.numero !== 'number' ||
          typeof datos.estado !== 'string'
        ) {
          throw noDisponible('HTTP 200 con un cuerpo fuera del contrato');
        }
        return solo<Operacion>(datos, CAMPOS);
      }
      const p = datos as Problema | null;
      if (status === 409 && p?.codigo === 'ESTADO_INVALIDO') {
        throw new ProblemaHttp(problemaReenviable({ ...p, status: 409 }));
      }
      return fallarConsulta(status, datos);
    },
  };
}
