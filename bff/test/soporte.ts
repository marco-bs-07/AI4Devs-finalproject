import { crearApp } from '../src/app';
import type { CatalogosClient, CuentaDeServicio } from '../src/clients/catalogosClient';
import type {
  Operacion,
  OperacionBandeja,
  OperacionesClient,
  RespuestaLoteFirma,
  BandejaLiberacion,
  RespuestaLoteLiberacion,
} from '../src/clients/operacionesClient';
import type { RegistroOperacion } from '../src/domain/registro';
import type { VerificarServicio } from '../src/clients/saludClient';
import type {
  CodigoTotp,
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
    totp?: CodigoTotp | Error;
    /** Respuesta de validarTotp: un booleano o un error (por defecto, solo '123456' es válido). */
    totpValido?: boolean | Error;
  } = {},
) {
  const llamadas: {
    autenticar: { rut: string; password: string }[];
    empresas: string[];
    totpActual: ContextoInterno[];
    validarTotp: { contexto: ContextoInterno; codigo: string }[];
  } = {
    autenticar: [],
    empresas: [],
    totpActual: [],
    validarTotp: [],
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
    async totpActual(contexto) {
      llamadas.totpActual.push(contexto);
      const totp = opciones.totp ?? { codigo: '081804', segundosRestantes: 17 };
      if (totp instanceof Error) throw totp;
      return totp;
    },
    async validarTotp(contexto, codigo) {
      llamadas.validarTotp.push({ contexto, codigo });
      const valido = opciones.totpValido ?? codigo === '123456';
      if (valido instanceof Error) throw valido;
      return valido;
    },
  };
  return { client, llamadas };
}

export function crearAppDePrueba(
  opciones: {
    usuarios?: UsuariosClient;
    catalogos?: CatalogosClient;
    operaciones?: OperacionesClient;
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
    operaciones: opciones.operaciones ?? operacionesFalso().client,
    gestorSesion: crearGestorSesion(SECRETO_SESION, reloj, opciones.cookieSecure ?? false),
    reloj,
  });
}

/** Extrae el valor de la cookie TAV_SESSION de un Set-Cookie. */
export function cookieSesion(setCookie: string[] | string | undefined): string | undefined {
  const lista = Array.isArray(setCookie) ? setCookie : setCookie ? [setCookie] : [];
  return lista.find((c) => c.startsWith('TAV_SESSION='));
}

/** Cuentas de la semilla del core (readme §1.4), por RUT titular. */
export const CUENTAS_POR_TITULAR: Record<string, CuentaDeServicio[]> = {
  '76123456-0': [
    { numero: '0011223344', moneda: 'CLP', saldo: 2_000_000_000, estado: 'ACTIVA' },
    { numero: '0011223345', moneda: 'CLP', saldo: 1_000_000, estado: 'ACTIVA' },
    { numero: '0011223346', moneda: 'CLP', saldo: 500_000_000, estado: 'BLOQUEADA' },
    { numero: '0011223347', moneda: 'CLP', saldo: 500_000_000, estado: 'ACTIVA' },
  ],
  '77654321-7': [{ numero: '0022334455', moneda: 'CLP', saldo: 300_000_000, estado: 'ACTIVA' }],
};

/** ms-feriados, ms-bancos y sim-core-cuentas falsos: registran las llamadas (con su contexto) y responden datos fijos. */
export function catalogosFalso(opciones: { fallo?: Error } = {}) {
  const llamadas: {
    feriados: { contexto: ContextoInterno; desde: string; hasta: string }[];
    bancos: { contexto: ContextoInterno; servicio: string }[];
    cuentas: { contexto: ContextoInterno; rutTitular: string }[];
  } = { feriados: [], bancos: [], cuentas: [] };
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
    async cuentas(contexto, rutTitular) {
      llamadas.cuentas.push({ contexto, rutTitular });
      if (opciones.fallo) throw opciones.fallo;
      return CUENTAS_POR_TITULAR[rutTitular] ?? [];
    },
  };
  return { client, llamadas };
}

/** Una fila de la bandeja de firma como la devuelve ms-operaciones. */
export const FILA_BANDEJA: OperacionBandeja = {
  id: '0f000000-0000-4000-8000-000000000003',
  numero: 1002,
  cuentaCargo: '0011223344',
  nombreBeneficiario: 'Servicios Andes SpA',
  bancoAbonoNombre: 'Banco Cordillera',
  monto: 120_000_000,
  fechaCurse: '2026-12-15',
  estado: 'REGISTRADA',
};

/** Bandeja de liberación de ms-operaciones (spec HU-05): una de hoy liberable y los saldos de Los Robles. */
export const BANDEJA_LIBERACION: BandejaLiberacion = {
  corteHorario: false,
  saldos: [
    { cuenta: '0011223344', saldo: 2_000_000_000, bloqueada: false },
    { cuenta: '0011223346', saldo: 500_000_000, bloqueada: true },
  ],
  operaciones: [
    {
      id: '0e000000-0000-4000-8000-000000000001',
      numero: 1010,
      cuentaCargo: '0011223344',
      nombreBeneficiario: 'Transportes Biobío SpA',
      bancoAbonoNombre: 'Banco Valle Central',
      monto: 30_000_000,
      fechaCurse: '2026-12-14',
      liberableAhora: true,
    },
  ],
};

/** ms-operaciones falso: registra las llamadas y responde una operación registrada (o el fallo indicado). */
export function operacionesFalso(opciones: { fallo?: Error } = {}) {
  const llamadas: {
    registrar: { contexto: ContextoInterno; cuerpo: RegistroOperacion }[];
    firmar: { contexto: ContextoInterno; operacionIds: string[] }[];
    bandejaFirma: ContextoInterno[];
    liberar: { contexto: ContextoInterno; operacionIds: string[] }[];
    bandejaLiberacion: ContextoInterno[];
  } = {
    registrar: [],
    firmar: [],
    bandejaFirma: [],
    liberar: [],
    bandejaLiberacion: [],
  };
  let numero = 1000;
  const client: OperacionesClient = {
    async registrar(contexto, cuerpo) {
      llamadas.registrar.push({ contexto, cuerpo });
      if (opciones.fallo) throw opciones.fallo;
      const operacion: Operacion = {
        id: `op-${numero}`,
        numero: numero++,
        ...cuerpo,
        glosa: cuerpo.glosa ?? null,
        bancoAbonoNombre: 'Banco Cordillera',
        estado: 'REGISTRADA',
        estadoCargo: 'SIN_CARGO',
        creadoEn: '2026-12-14T12:00:00-03:00',
      };
      return operacion;
    },
    async firmar(contexto, operacionIds) {
      llamadas.firmar.push({ contexto, operacionIds });
      if (opciones.fallo) throw opciones.fallo;
      const respuesta: RespuestaLoteFirma = {
        resumen: { total: operacionIds.length, exitosas: operacionIds.length, rechazadas: 0 },
        resultados: operacionIds.map((id, i) => ({
          operacionId: id,
          numero: 1000 + i,
          resultado: 'FIRMA_PARCIAL',
          estado: 'FIRMA_PARCIAL',
          grupo: 'Directorio',
          codigoError: null,
          mensaje: null,
        })),
      };
      return respuesta;
    },
    async bandejaFirma(contexto) {
      llamadas.bandejaFirma.push(contexto);
      if (opciones.fallo) throw opciones.fallo;
      return [FILA_BANDEJA];
    },
    async liberar(contexto, operacionIds) {
      llamadas.liberar.push({ contexto, operacionIds });
      if (opciones.fallo) throw opciones.fallo;
      const respuesta: RespuestaLoteLiberacion = {
        resumen: { total: operacionIds.length, exitosas: operacionIds.length, rechazadas: 0 },
        resultados: operacionIds.map((id, i) => ({
          operacionId: id,
          numero: 1010 + i,
          resultado: 'LIBERADA',
          estado: 'LIBERADA',
          estadoCargo: 'APLICADO',
          fechaCurse: '2026-12-14',
          codigoError: null,
          mensaje: null,
        })),
      };
      return respuesta;
    },
    async bandejaLiberacion(contexto) {
      llamadas.bandejaLiberacion.push(contexto);
      if (opciones.fallo) throw opciones.fallo;
      return BANDEJA_LIBERACION;
    },
  };
  return { client, llamadas };
}
