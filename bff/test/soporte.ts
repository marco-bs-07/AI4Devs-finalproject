import { crearApp } from '../src/app';
import type { CatalogosClient } from '../src/clients/catalogosClient';
import type { VerificarServicio } from '../src/clients/saludClient';
import type {
  EmpresaDeUsuario,
  UsuarioAutenticado,
  UsuariosClient,
} from '../src/clients/usuariosClient';
import type { Reloj } from '../src/domain/reloj';
import { crearGestorSesion } from '../src/seguridad/gestorSesion';
import type { ContextoInterno } from '../src/seguridad/jwtInterno';

export const SECRETO_SESION = 'secreto-de-sesion-solo-para-tests-32-bytes';
export const SECRETO_INTERNO = 'secreto-interno-solo-para-tests-de-32-bytes';
export const PASSWORD = 'Austral2026!';

export const ANA: UsuarioAutenticado = { id: 'a-1', rut: '12345678-5', nombre: 'Ana Delegada' };
export const ELENA: UsuarioAutenticado = {
  id: 'a-5',
  rut: '18765432-7',
  nombre: 'Elena Apoderada',
};

export const LOS_ROBLES_ANA: EmpresaDeUsuario = {
  empresaId: 'e-1',
  rut: '76123456-0',
  razonSocial: 'Inversiones Los Robles SpA',
  tipo: 'DELEGADO',
  funcionalidades: ['ANULAR', 'CONSULTAR', 'LIBERAR', 'REGISTRAR'],
};

/** Reloj controlable por los tests. */
export function relojManual(inicio = new Date('2026-12-14T15:00:00Z')) {
  let ahora = inicio.getTime();
  const reloj: Reloj = () => new Date(ahora);
  return { reloj, avanzar: (ms: number) => (ahora += ms) };
}

/** ms-usuarios falso: registra las llamadas y responde según los datos configurados. */
export function usuariosFalso(
  opciones: {
    usuarios?: Record<string, UsuarioAutenticado>;
    empresas?: Record<string, EmpresaDeUsuario[]>;
    fallo?: Error;
  } = {},
) {
  const llamadas: { autenticar: { rut: string; password: string }[]; empresas: string[] } = {
    autenticar: [],
    empresas: [],
  };
  const usuarios = opciones.usuarios ?? { [ANA.rut]: ANA };
  const empresas = opciones.empresas ?? { [ANA.id]: [LOS_ROBLES_ANA] };
  const client: UsuariosClient = {
    async autenticar(rut, password) {
      llamadas.autenticar.push({ rut, password });
      const u = usuarios[rut];
      return u && password === PASSWORD ? u : null;
    },
    async empresas(usuario) {
      llamadas.empresas.push(usuario.id);
      if (opciones.fallo) throw opciones.fallo;
      return empresas[usuario.id] ?? [];
    },
  };
  return { client, llamadas };
}

export function crearAppDePrueba(
  opciones: {
    usuarios?: UsuariosClient;
    catalogos?: CatalogosClient;
    verificar?: VerificarServicio;
    reloj?: Reloj;
    cookieSecure?: boolean;
  } = {},
) {
  const reloj = opciones.reloj ?? relojManual().reloj;
  return crearApp({
    servicios: { 'ms-usuarios': 'http://usuarios', 'ms-operaciones': 'http://operaciones' },
    verificarServicio: opciones.verificar ?? (async () => 'UP'),
    usuarios: opciones.usuarios ?? usuariosFalso().client,
    catalogos: opciones.catalogos ?? catalogosFalso().client,
    gestorSesion: crearGestorSesion(SECRETO_SESION, reloj, opciones.cookieSecure ?? false),
    reloj,
  });
}

/** Extrae el valor de la cookie TAV_SESSION de un Set-Cookie. */
export function cookieSesion(setCookie: string[] | string | undefined): string | undefined {
  const lista = Array.isArray(setCookie) ? setCookie : setCookie ? [setCookie] : [];
  return lista.find((c) => c.startsWith('TAV_SESSION='));
}

/** ms-feriados y ms-bancos falsos: registran las llamadas (con su contexto) y responden datos fijos. */
export function catalogosFalso(opciones: { fallo?: Error } = {}) {
  const llamadas: {
    feriados: { contexto: ContextoInterno; desde: string; hasta: string }[];
    bancos: { contexto: ContextoInterno; servicio: string }[];
  } = { feriados: [], bancos: [] };
  const client: CatalogosClient = {
    async feriados(contexto, desde, hasta) {
      llamadas.feriados.push({ contexto, desde, hasta });
      if (opciones.fallo) throw opciones.fallo;
      return [
        { fecha: '2026-12-25', descripcion: 'Navidad', tipo: 'RELIGIOSO', irrenunciable: true },
        {
          fecha: '2026-12-31',
          descripcion: 'Feriado bancario de fin de año',
          tipo: 'BANCARIO',
          irrenunciable: false,
        },
      ];
    },
    async bancos(contexto, servicio) {
      llamadas.bancos.push({ contexto, servicio });
      if (opciones.fallo) throw opciones.fallo;
      return [
        {
          codigo: '101',
          nombre: 'Banco Austral',
          rut: '97101000-2',
          vigente: true,
          servicios: [{ servicio: 'LBTR', habilitado: true }],
        },
      ];
    },
  };
  return { client, llamadas };
}
