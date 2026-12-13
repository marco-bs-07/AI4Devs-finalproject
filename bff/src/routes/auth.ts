import { Router } from 'express';
import { z } from 'zod';
import type { UsuariosClient } from '../clients/usuariosClient';
import { problema, ProblemaHttp, type ErrorCampo } from '../domain/problema';
import { segundos, type Reloj } from '../domain/reloj';
import { normalizarRut } from '../domain/rut';
import type { DatosSesion, Sesion } from '../domain/sesion';
import type { GestorSesion } from '../seguridad/gestorSesion';

const MAX_BYTES_PASSWORD = 72; // bcrypt ignora lo que excede 72 bytes

const LoginSchema = z.object({ rut: z.string().trim().min(1), password: z.string().min(1) });

/** Campo ausente o vacío → OBLIGATORIO; tipo incorrecto → VALOR_INVALIDO (catálogo del readme §4). */
function codigoDe(issue: z.core.$ZodIssue, body: unknown): string {
  const campo = issue.path[0];
  const valor =
    typeof body === 'object' && body !== null && typeof campo === 'string'
      ? (body as Record<string, unknown>)[campo]
      : undefined;
  return valor === undefined || valor === null || issue.code === 'too_small'
    ? 'OBLIGATORIO'
    : 'VALOR_INVALIDO';
}

export const aRespuesta = ({ usuario, empresaActiva, empresas }: DatosSesion): Sesion => ({
  usuario,
  empresaActiva,
  empresas,
});

/** POST /api/v1/auth/login y /logout (spec HU-01). */
export function rutasAuth(usuarios: UsuariosClient, gestor: GestorSesion, reloj: Reloj): Router {
  const router = Router();

  router.post('/login', async (req, res) => {
    const errores: ErrorCampo[] = [];
    const entrada = LoginSchema.safeParse(req.body);
    if (!entrada.success) {
      for (const issue of entrada.error.issues) {
        errores.push({ campo: String(issue.path[0] ?? 'body'), codigo: codigoDe(issue, req.body) });
      }
    }
    const rut = entrada.success ? normalizarRut(entrada.data.rut) : null;
    if (entrada.success && !rut) errores.push({ campo: 'rut', codigo: 'RUT_INVALIDO' });
    if (entrada.success && Buffer.byteLength(entrada.data.password, 'utf8') > MAX_BYTES_PASSWORD) {
      errores.push({ campo: 'password', codigo: 'LONGITUD_INVALIDA' });
    }
    if (errores.length > 0 || !entrada.success || !rut) {
      throw new ProblemaHttp(
        problema(400, 'SOLICITUD_INVALIDA', 'Solicitud inválida', 'Revise los campos', errores),
      );
    }

    const usuario = await usuarios.autenticar(rut, entrada.data.password);
    if (!usuario) {
      throw new ProblemaHttp(
        problema(
          401,
          'CREDENCIALES_INVALIDAS',
          'Credenciales inválidas',
          'RUT o contraseña incorrectos',
        ),
      );
    }
    // Solo con la contraseña correcta se informa la falta de empresas (no permite enumerar usuarios)
    const empresas = await usuarios.empresas(usuario);
    const primera = empresas[0];
    if (!primera) {
      throw new ProblemaHttp(
        problema(403, 'SIN_EMPRESAS', 'Sin empresas', 'Su usuario no tiene empresas habilitadas'),
      );
    }

    // HU-02 mínima: la empresa activa es la primera (ms-usuarios las entrega ordenadas por razón social)
    const datos: DatosSesion = {
      usuario,
      empresaActiva: {
        id: primera.empresaId,
        rut: primera.rut,
        razonSocial: primera.razonSocial,
        tipo: primera.tipo,
        funcionalidades: primera.funcionalidades,
      },
      empresas: empresas.map((e) => ({ id: e.empresaId, rut: e.rut, razonSocial: e.razonSocial })),
      inicioLogin: segundos(reloj),
    };
    gestor.emitir(res, datos);
    res.json(aRespuesta(datos));
  });

  /** Idempotente: sin sesión también responde 204. */
  router.post('/logout', (_req, res) => {
    gestor.borrar(res);
    res.status(204).end();
  });

  return router;
}
