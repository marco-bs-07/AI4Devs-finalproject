import { problema, problemaReenviable, ProblemaHttp, type Problema } from '../domain/problema';
import type { UsuarioDeEmpresa } from '../domain/consulta';
import type { Funcionalidad, TipoUsuario } from '../domain/sesion';
import type { ContextoInterno, FirmadorJwtInterno } from '../seguridad/jwtInterno';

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

/** Código vigente del token virtual (HU-10). `codigo` es texto: conserva los ceros a la izquierda. */
export interface CodigoTotp {
  codigo: string;
  segundosRestantes: number;
}

/** Puerto hacia ms-usuarios (inyectable en los tests). */
export interface UsuariosClient {
  /** null si las credenciales no son válidas (401 CREDENCIALES_INVALIDAS de ms-usuarios). */
  autenticar(rut: string, password: string): Promise<UsuarioAutenticado | null>;
  empresas(usuario: UsuarioAutenticado): Promise<EmpresaDeUsuario[]>;
  /**
   * Código vigente del propio usuario (solo con el perfil demo de ms-usuarios). Sin ese perfil →
   * 404 TOKEN_VIRTUAL_NO_DISPONIBLE; cualquier otra falla → 503.
   */
  totpActual(contexto: ContextoInterno): Promise<CodigoTotp>;
  /**
   * Valida y consume un código TOTP del propio usuario (HU-04, RN-15): true o false según ms-usuarios.
   * Cualquier otra respuesta → 503 (nunca se da por bueno un código dudoso).
   */
  validarTotp(contexto: ContextoInterno, codigo: string): Promise<boolean>;
  /**
   * Usuarios de la empresa activa, con id, RUT y nombre (HU-06, decisión D2). Cualquier falla → 503: quien llama
   * decide si degrada.
   */
  usuariosDeEmpresa(contexto: ContextoInterno): Promise<UsuarioDeEmpresa[]>;
}

const esCodigoTotp = (c: unknown): c is CodigoTotp => {
  const v = c as CodigoTotp | null;
  return (
    typeof v?.codigo === 'string' &&
    /^[0-9]{6}$/.test(v.codigo) &&
    Number.isInteger(v.segundosRestantes) &&
    v.segundosRestantes >= 1 &&
    v.segundosRestantes <= 30
  );
};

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

    async totpActual(contexto) {
      const r = await llamar(
        `/usuarios/${encodeURIComponent(contexto.usuarioId)}/totp/actual`,
        firmador.deUsuario(contexto),
      );
      const cuerpo = (await r.json().catch(() => null)) as unknown;
      if (r.ok && esCodigoTotp(cuerpo)) {
        return { codigo: cuerpo.codigo, segundosRestantes: cuerpo.segundosRestantes };
      }
      const codigo = (cuerpo as Problema | null)?.codigo;
      // Solo el 404 del manejador común (ruta inexistente sin el perfil demo) significa "no disponible"
      if (r.status === 404 && codigo === 'RECURSO_NO_ENCONTRADO') {
        throw new ProblemaHttp(
          problema(
            404,
            'TOKEN_VIRTUAL_NO_DISPONIBLE',
            'Token virtual no disponible',
            'El token virtual no está disponible en esta instalación',
          ),
        );
      }
      // Nunca se registra el cuerpo: si fuera un 200 malformado podría llevar el código
      throw noDisponible(
        `totp/actual HTTP ${r.status} ${r.ok ? 'cuerpo inválido' : (codigo ?? '')}`.trim(),
      );
    },

    async validarTotp(contexto, codigo) {
      const r = await llamar(
        `/usuarios/${encodeURIComponent(contexto.usuarioId)}/totp/validar`,
        firmador.deUsuario(contexto),
        { method: 'POST', body: JSON.stringify({ codigo }) },
      );
      const cuerpo = (await r.json().catch(() => null)) as {
        valido?: unknown;
        codigo?: unknown;
      } | null;
      if (r.status === 200 && typeof cuerpo?.valido === 'boolean') {
        return cuerpo.valido;
      }
      // El código del usuario nunca va a la causa (que sí se registra)
      throw noDisponible(
        `totp/validar HTTP ${r.status} ${typeof cuerpo?.codigo === 'string' ? cuerpo.codigo : ''}`.trim(),
      );
    },

    async usuariosDeEmpresa(contexto) {
      const r = await llamar(
        `/empresas/${encodeURIComponent(contexto.empresaId ?? '')}/usuarios`,
        firmador.deUsuario(contexto),
      );
      const cuerpo = (await r.json().catch(() => null)) as unknown;
      if (
        r.status === 200 &&
        Array.isArray(cuerpo) &&
        cuerpo.every(
          (u) =>
            typeof u?.id === 'string' &&
            typeof u?.rut === 'string' &&
            typeof u?.nombre === 'string',
        )
      ) {
        return (cuerpo as UsuarioDeEmpresa[]).map(({ id, rut, nombre }) => ({ id, rut, nombre }));
      }
      throw noDisponible(
        `empresas/usuarios HTTP ${r.status} ${(cuerpo as Problema | null)?.codigo ?? ''}`.trim(),
      );
    },
  };
}
