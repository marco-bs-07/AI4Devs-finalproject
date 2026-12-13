import { problema, ProblemaHttp, type Problema } from '../domain/problema';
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
  /** null si las credenciales no son válidas (401 de ms-usuarios). */
  autenticar(rut: string, password: string): Promise<UsuarioAutenticado | null>;
  empresas(usuario: UsuarioAutenticado): Promise<EmpresaDeUsuario[]>;
}

const noDisponible = () =>
  new ProblemaHttp(
    problema(
      503,
      'SERVICIO_NO_DISPONIBLE',
      'Servicio no disponible',
      'Intente nuevamente más tarde',
    ),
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
    } catch {
      throw noDisponible(); // timeout o servicio caído
    }
  };

  /** Un 400 de ms-usuarios se reenvía tal cual (RFC 7807); cualquier otro error es 503. */
  const fallar = async (respuesta: Response): Promise<never> => {
    if (respuesta.status === 400) {
      const cuerpo = (await respuesta.json().catch(() => null)) as Problema | null;
      if (cuerpo?.codigo) throw new ProblemaHttp(cuerpo);
    }
    throw noDisponible();
  };

  return {
    async autenticar(rut, password) {
      const r = await llamar('/usuarios/autenticar', firmador.deServicio(), {
        method: 'POST',
        body: JSON.stringify({ rut, password }),
      });
      if (r.status === 401) return null;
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
