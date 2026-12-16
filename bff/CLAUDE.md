# CLAUDE.md — bff/ (Node 22 + Express + TypeScript)

Complementa el CLAUDE.md raíz. El BFF es la **única puerta de entrada** del frontend. No tiene base de datos.

## Comandos
- `npm run dev` (watch), `npm run build`, `npm test` (Jest + Supertest), `npm run lint`.
- Node 22 (`.nvmrc` en la raíz). TypeScript `strict: true`.

## Estructura (readme §2.3)
```
src/
  app.ts            # crea la app Express (sin listen) → la usan los tests
  server.ts         # listen
  config/           # lectura y validación de env con zod; falla al arrancar si falta algo
  routes/           # /api/v1/auth, /sesion, /operaciones, /catalogos (un router por recurso)
  middlewares/      # sesion, autorizar(funcionalidad), totp, correlationId, errores
  clients/          # un cliente por microservicio (usuariosClient, operacionesClient…)
  domain/           # utilidades puras: rut (módulo 11), errores de la API
```

## Reglas
- **Errores** en **RFC 7807** (`application/problem+json`, readme §4): `{type, title, status, detail, codigo, errores?: [{campo, codigo}]}`. El BFF reenvía tal cual los problemas de los microservicios y genera los suyos con el mismo formato.
- **Validación** de todo body/query/params con `zod` en la ruta. Si es inválido: 400 con `codigo: "SOLICITUD_INVALIDA"` y `errores[]` por campo.
- **Sesión:**
  - JWT HS256 en la cookie `TAV_SESSION` (`httpOnly`, `SameSite=Strict`, `Secure` según `COOKIE_SECURE`, path `/`), con `iss`/`aud` `tav-portal`. Lo gestiona `seguridad/gestorSesion.ts`;
  - 15 min de inactividad, renovada en cada petición (`requiereSesion`), con un tope absoluto de 8 h desde el login.
  - Sin estado: el logout borra la cookie, pero no la revoca (riesgo aceptado en la spec de HU-01).
  - El token **nunca** va en el body ni en JS.
- **Empresa activa:** vive en la sesión (claim). En la entrega 2 se usa la versión mínima: la primera empresa del usuario.
- **Autorización:** `autorizar('REGISTRAR')` comprueba la funcionalidad en la empresa activa. Firmar exige además `tipo === 'APODERADO'`.
  - Sin sesión → 401 `NO_AUTENTICADO`.
  - Sin funcionalidad → 403 `SIN_FUNCIONALIDAD`.
- **Hora:** siempre con el `Reloj` inyectable (`domain/reloj.ts`), nunca `Date.now()` directo en la lógica.
- **JWT interno:** `seguridad/jwtInterno.ts`. Por cada llamada a un microservicio se firma un token corto (60 s) con `{usuarioId, rut, empresaId, empresaRut, tipo, funcionalidades}` y se envía como `Authorization: Bearer`. Se propaga `X-Correlation-Id`.
- **Clientes:** `fetch` nativo con `AbortSignal.timeout(3000)` (`TIMEOUT_SERVICIOS_MS`). ms-operaciones usa 10 s (`TIMEOUT_OPERACIONES_MS`): consulta en secuencia a tres servicios. La liberación usa 20 s (`TIMEOUT_LIBERACION_MS`): el lote corta a los 8 s, más el cargo y la reversa de la operación en curso (HU-05).
  - Los problemas RFC 7807 del servicio se reenvían con su `status`.
  - Un timeout o caída → 503 `SERVICIO_NO_DISPONIBLE`.
  - Excepción (HU-06): el detalle de una operación pide en paralelo los usuarios de la empresa a ms-usuarios para mostrar nombres; si esa llamada falla, el detalle se responde igual, sin nombres.
  - Nunca se filtra el stack trace.
- **Hora:** cualquier lógica de fecha usa `now()` inyectable (`domain/reloj.ts`), con zona `America/Santiago`.
- **Logs:** `pino` + `pino-http`. Se redactan `password`, `totp`, `cookie`, `authorization` y las cuentas.
- `helmet` y CORS restringido al origen del portal.

## Tests
- Jest + Supertest contra `app.ts`. Los microservicios se simulan con `nock` (o con un servidor HTTP falso). Nunca se llama a servicios reales.
- Cada middleware tiene tests de su camino feliz y de sus rechazos (401/403/400/503).
