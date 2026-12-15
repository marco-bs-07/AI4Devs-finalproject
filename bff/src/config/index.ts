import { z } from 'zod';

const secreto = (nombre: string) =>
  z
    .string({ error: `${nombre} es obligatorio` })
    .refine((v) => Buffer.byteLength(v, 'utf8') >= 32, `${nombre} debe tener al menos 32 bytes`);

/** Configuración validada al arrancar: si falta algo, el proceso termina con un error claro. */
const esquema = z
  .object({
    PORT: z.coerce.number().int().positive().default(3000),
    NODE_ENV: z.enum(['development', 'production', 'test']).default('development'),
    LOG_LEVEL: z
      .enum(['fatal', 'error', 'warn', 'info', 'debug', 'trace', 'silent'])
      .default('info'),
    MS_USUARIOS_URL: z.url().default('http://ms-usuarios:8081'),
    MS_OPERACIONES_URL: z.url().default('http://ms-operaciones:8082'),
    MS_FERIADOS_URL: z.url().default('http://ms-feriados:8083'),
    MS_BANCOS_URL: z.url().default('http://ms-bancos:8084'),
    SIM_FIRMAS_PODERES_URL: z.url().default('http://sim-firmas-poderes:8085'),
    SIM_CORE_CUENTAS_URL: z.url().default('http://sim-core-cuentas:8086'),
    TIMEOUT_SERVICIOS_MS: z.coerce.number().int().positive().default(3000),
    // ms-operaciones consulta en secuencia a feriados, bancos y core (hasta 3 × 3 s): espera más (spec HU-03)
    TIMEOUT_OPERACIONES_MS: z.coerce.number().int().positive().default(10000),
    // La liberación corta el lote a los 8 s, más la operación en curso (cargo y reversa en el core): spec HU-05, T1
    TIMEOUT_LIBERACION_MS: z.coerce.number().int().positive().default(20000),
    JWT_SESION_SECRET: secreto('JWT_SESION_SECRET'),
    JWT_INTERNO_SECRET: secreto('JWT_INTERNO_SECRET'),
    COOKIE_SECURE: z
      .enum(['true', 'false'])
      .default('false')
      .transform((v) => v === 'true'),
  })
  .refine((c) => c.JWT_SESION_SECRET !== c.JWT_INTERNO_SECRET, {
    message: 'JWT_SESION_SECRET y JWT_INTERNO_SECRET deben ser distintos',
    path: ['JWT_SESION_SECRET'],
  });

export type Config = z.infer<typeof esquema>;

export function cargarConfig(env: NodeJS.ProcessEnv = process.env): Config {
  const resultado = esquema.safeParse(env);
  if (!resultado.success) {
    throw new Error(`Configuración inválida del BFF: ${z.prettifyError(resultado.error)}`);
  }
  return resultado.data;
}

/** URL base de cada microservicio, por nombre lógico. */
export function urlsServicios(config: Config): Record<string, string> {
  return {
    'ms-usuarios': config.MS_USUARIOS_URL,
    'ms-operaciones': config.MS_OPERACIONES_URL,
    'ms-feriados': config.MS_FERIADOS_URL,
    'ms-bancos': config.MS_BANCOS_URL,
    'sim-firmas-poderes': config.SIM_FIRMAS_PODERES_URL,
    'sim-core-cuentas': config.SIM_CORE_CUENTAS_URL,
  };
}
