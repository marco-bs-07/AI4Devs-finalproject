import pino from 'pino';
import { crearApp } from './app';
import { crearVerificadorHttp } from './clients/saludClient';
import { cargarConfig, urlsServicios } from './config';

const config = cargarConfig();
const log = pino({ level: config.LOG_LEVEL, base: { servicio: 'bff' } });

const app = crearApp({
  servicios: urlsServicios(config),
  verificarServicio: crearVerificadorHttp(config.TIMEOUT_SERVICIOS_MS),
  log,
});

app.listen(config.PORT, () => log.info({ puerto: config.PORT }, 'BFF escuchando'));
