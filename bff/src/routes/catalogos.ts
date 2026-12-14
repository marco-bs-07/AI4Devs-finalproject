import { Router, type Request } from 'express';
import type { CatalogosClient } from '../clients/catalogosClient';
import { esFechaIso, fechaMinimaCurse, hoyEnChile, sumarDias } from '../domain/fecha';
import { problema, ProblemaHttp, type ErrorCampo } from '../domain/problema';
import type { Reloj } from '../domain/reloj';
import type { DatosSesion } from '../domain/sesion';
import type { ContextoInterno } from '../seguridad/jwtInterno';

/** Ventana de fechas de curse (RN-04): hoy..hoy+15 días corridos. */
export const DIAS_VENTANA_CURSE = 15;
const SERVICIOS = ['LBTR', 'TEF'] as const;
const CACHE_CONTROL = 'private, max-age=300';
/** Sin rango, la respuesta depende de "hoy": no se reutiliza (evita un hoy desfasado pasada la medianoche). */
const SIN_CACHE = 'private, no-cache';

export const contextoDe = (s: DatosSesion): ContextoInterno => ({
  usuarioId: s.usuario.id,
  rut: s.usuario.rut,
  empresaId: s.empresaActiva.id,
  empresaRut: s.empresaActiva.rut,
  tipo: s.empresaActiva.tipo,
  funcionalidades: s.empresaActiva.funcionalidades,
});

const invalida = (errores: ErrorCampo[]) =>
  new ProblemaHttp(
    problema(400, 'SOLICITUD_INVALIDA', 'Solicitud inválida', 'Revise los parámetros', errores),
  );

/** Un parámetro de query: ausente → undefined; repetido (array) o no texto → inválido. */
function parametro(req: Request, nombre: string): { valor?: string; invalido: boolean } {
  const v = req.query[nombre];
  if (v === undefined) return { invalido: false };
  return typeof v === 'string' ? { valor: v, invalido: false } : { invalido: true };
}

/**
 * GET /api/v1/catalogos/feriados y /bancos (spec HU-11) y /cuentas (spec HU-12a). El montaje exige sesión; no se exige una
 * funcionalidad concreta (datos de referencia). Respuesta reducida a lo que usa la UI.
 */
export function rutasCatalogos(catalogos: CatalogosClient, reloj: Reloj): Router {
  const router = Router();

  router.get('/feriados', async (req, res) => {
    const desde = parametro(req, 'desde');
    const hasta = parametro(req, 'hasta');
    const errores: ErrorCampo[] = [];
    for (const [nombre, p] of [
      ['desde', desde],
      ['hasta', hasta],
    ] as const) {
      if (p.invalido || (p.valor !== undefined && !esFechaIso(p.valor))) {
        errores.push({ campo: nombre, codigo: p.valor === '' ? 'OBLIGATORIO' : 'VALOR_INVALIDO' });
      }
    }
    // O los dos o ninguno
    if (errores.length === 0 && (desde.valor === undefined) !== (hasta.valor === undefined)) {
      errores.push({ campo: desde.valor === undefined ? 'desde' : 'hasta', codigo: 'OBLIGATORIO' });
    }
    if (errores.length > 0) throw invalida(errores);

    const hoy = hoyEnChile(reloj);
    const rango = {
      desde: desde.valor ?? hoy,
      hasta: hasta.valor ?? sumarDias(hoy, DIAS_VENTANA_CURSE),
    };
    const feriados = await catalogos.feriados(
      contextoDe(res.locals.sesion!),
      rango.desde,
      rango.hasta,
    );
    res.set('Cache-Control', desde.valor === undefined ? SIN_CACHE : CACHE_CONTROL).json({
      hoy,
      // Ayuda de UI (decisión 1 de HU-03); la regla la impone ms-operaciones con CORTE_HORARIO
      fechaMinimaCurse: fechaMinimaCurse(reloj),
      ...rango,
      feriados: feriados.map(({ fecha, descripcion }) => ({ fecha, descripcion })),
    });
  });

  router.get('/bancos', async (req, res) => {
    const servicio = parametro(req, 'servicio');
    if (servicio.invalido || !SERVICIOS.includes(servicio.valor as (typeof SERVICIOS)[number])) {
      throw invalida([
        {
          campo: 'servicio',
          codigo: servicio.invalido || servicio.valor ? 'VALOR_INVALIDO' : 'OBLIGATORIO',
        },
      ]);
    }
    const bancos = await catalogos.bancos(
      contextoDe(res.locals.sesion!),
      servicio.valor as (typeof SERVICIOS)[number],
    );
    res
      .set('Cache-Control', CACHE_CONTROL)
      .json(bancos.map(({ codigo, nombre }) => ({ codigo, nombre })));
  });

  /**
   * Cuentas de la empresa activa: el RUT sale de la sesión, nunca de la petición (RN-02). Sin saldo ni
   * estado: el saldo solo se muestra al liberar y el bloqueo lo controla el core al cargar (spec HU-12a).
   * Depende de la empresa activa, así que no se reutiliza desde la caché del navegador.
   */
  router.get('/cuentas', async (_req, res) => {
    const sesion = res.locals.sesion!;
    const cuentas = await catalogos.cuentas(contextoDe(sesion), sesion.empresaActiva.rut);
    res
      .set('Cache-Control', SIN_CACHE)
      .json(cuentas.map(({ numero, moneda }) => ({ numero, moneda })));
  });

  return router;
}
