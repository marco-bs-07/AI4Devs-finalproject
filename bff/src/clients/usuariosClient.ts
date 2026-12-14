import { problema, problemaReenviable, ProblemaHttp, type Problema } from '../domain/problema';
import type { Funcionalidad, TipoUsuario } from '../domain/sesion';
import type { FirmadorJwtInterno } from '../seguridad/jwtInterno';

export interface UsuarioAutenticado {
  id: string;
  rut: string;
  nombre: string;
}

export interface EmpresaDeUsuario {
  empresaId: string;
  rut: string;
  razonSocial: string;
  tipo: TipoUsuario;
  funcionalidades: Funcionalidad[];
}

/** Puerto hacia ms-usuarios (inyectable en los tests). */
export interface UsuariosClient {
  /** null si las credenciales no son válidas (401 CREDENCIALES_INVALIDAS de ms-usuarios). */
  autenticar(rut: string, password: string): Promise<UsuarioAutenticado | null>;
  empresas(usuario: UsuarioAutenticado): Promise<EmpresaDeUsuario[]>;
}

const noDisponible = (causa: string) =>
  new ProblemaHttp(
    problema(
      503,
      'SERVICIO_NO_DISPONIBLE',
      'Servicio no disponible',
      'Intente nuevamente más tarde',
    ),
    `ms-usuarios: ${causa}`,
  );

export function crearUsuariosClient(
  urlBase: string,
  firmador: FirmadorJwtInterno,
  timeoutMs: number,
  correlationId: () => string | undefined = () => undefined,
): UsuariosClient {
  const llamar = async (ruta: string, token: string, init: RequestInit = {}): Promise<Response> => {
    const cid = correlationId();
    try {
      return await fetch(`${urlBase}${ruta}`, {
        ...init,
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${token}`,
          ...(cid ? { 'X-Correlation-Id': cid } : {}),
        },
        signal: AbortSignal.timeout(timeoutMs),
      });
    } catch (e) {
      throw noDisponible(`sin respuesta (${(e as Error).name})`); // timeout o servicio caído
    }
  };

  /** Un 400 de ms-usuarios se reenvía tal cual (RFC 7807); cualquier otro error es 503. */
  const fallar = async (respuesta: Response): Promise<never> => {
    const cuerpo = (await respuesta.json().catch(() => null)) as Problema | null;
    if (respuesta.status === 400 && cuerpo?.codigo) {
      throw new ProblemaHttp(problemaReenviable({ ...cuerpo, status: 400 }));
    }
    throw noDisponible(`HTTP ${respuesta.status} ${cuerpo?.codigo ?? ''}`.trim());
  };

  return {
    async autenticar(rut, password) {
      const r = await llamar('/usuarios/autenticar', firmador.deServicio(), {
        method: 'POST',
        body: JSON.stringify({ rut, password }),
      });
      if (r.status === 401) {
        // Solo CREDENCIALES_INVALIDAS es un error del usuario. Otro 401 (p. ej. TOKEN_INTERNO_INVALIDO por
        // secretos distintos) es una falla de configuración: 503 y queda en el log, nunca "clave incorrecta".
        const cuerpo = (await r.json().catch(() => null)) as Problema | null;
        if (cuerpo?.codigo === 'CREDENCIALES_INVALIDAS') return null;
        throw noDisponible(`HTTP 401 ${cuerpo?.codigo ?? 'sin código'}`);
      }
      if (!r.ok) return fallar(r);
      return (await r.json()) as UsuarioAutenticado;
    },

    async empresas(usuario) {
      const token = firmador.deUsuario({ usuarioId: usuario.id, rut: usuario.rut });
      const r = await llamar(`/usuarios/${encodeURIComponent(usuario.id)}/empresas`, token);
      if (!r.ok) return fallar(r);
      return (await r.json()) as EmpresaDeUsuario[];
    },
  };
}
