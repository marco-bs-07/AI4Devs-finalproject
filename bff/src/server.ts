import pino from 'pino';
import { crearApp } from './app';
import { crearVerificadorHttp } from './clients/saludClient';
import { crearCatalogosClient } from './clients/catalogosClient';
import { crearOperacionesClient } from './clients/operacionesClient';
import { crearUsuariosClient } from './clients/usuariosClient';
import { correlationIdActual } from './middlewares/correlationId';
import { cargarConfig, urlsServicios } from './config';
import { relojSistema } from './domain/reloj';
import { crearGestorSesion } from './seguridad/gestorSesion';
import { crearFirmadorJwtInterno } from './seguridad/jwtInterno';

const config = cargarConfig();
const log = pino({ level: config.LOG_LEVEL, base: { servicio: 'bff' } });
const reloj = relojSistema;
const firmador = crearFirmadorJwtInterno(config.JWT_INTERNO_SECRET, reloj);

const app = crearApp({
  servicios: urlsServicios(config),
  verificarServicio: crearVerificadorHttp(config.TIMEOUT_SERVICIOS_MS),
  usuarios: crearUsuariosClient(
    config.MS_USUARIOS_URL,
    firmador,
    config.TIMEOUT_SERVICIOS_MS,
    correlationIdActual,
  ),
  catalogos: crearCatalogosClient(
    {
      feriados: config.MS_FERIADOS_URL,
      bancos: config.MS_BANCOS_URL,
      cuentas: config.SIM_CORE_CUENTAS_URL,
    },
    firmador,
    config.TIMEOUT_SERVICIOS_MS,
    correlationIdActual,
  ),
  operaciones: crearOperacionesClient(
    config.MS_OPERACIONES_URL,
    firmador,
    config.TIMEOUT_OPERACIONES_MS,
    correlationIdActual,
    config.TIMEOUT_LIBERACION_MS,
  ),
  gestorSesion: crearGestorSesion(config.JWT_SESION_SECRET, reloj, config.COOKIE_SECURE),
  reloj,
  log,
});

app.listen(config.PORT, () => log.info({ puerto: config.PORT }, 'BFF escuchando'));
