# HU-01 · Iniciar sesión con RUT y contraseña (+ empresa activa mínima)
Issue: #2 · Rama: `hu-01-login` · Reglas: RN-07 · Milestone: Entrega 2 · Depende de: TEC-01 (#1)

## Alcance
**Entra**
- Login con RUT + contraseña contra `ms-usuarios` (bcrypt, coste 12).
- Sesión del portal: JWT HS256 en la cookie **`TAV_SESSION`** (nombre del readme §4; `HttpOnly`, `SameSite=Strict`, `Path=/`, sin `Domain`, `Secure` si `COOKIE_SECURE=true`).
  - Caduca tras **15 min de inactividad**: se reemite en cada petición autenticada con respuesta distinta de 401.
  - Tope absoluto de **8 h** desde el login (claim `iat_login`).
  - La sesión **no tiene estado**: un logout borra la cookie en el navegador, pero una copia robada valdría hasta su `exp` (≤ 15 min). Se acepta y se documenta (ver la pregunta 2).
- Logout.
- **HU-02 en versión mínima:** la empresa activa es la primera empresa activa del usuario (orden por `razon_social`). El menú se construye con las funcionalidades del usuario en esa empresa.
- JWT interno BFF → microservicios (TAV-BE-02): emisión en el BFF y filtro de validación en **todos** los servicios Java (librería común, ver Diseño).
- Esqueleto del portal autenticado: layout con cabecera (usuario, empresa activa y logout), menú perfilado y guards. Las opciones del menú llevan a páginas "En construcción" hasta que llegue su HU.

**No entra**
- Selector y cambio de empresa (HU-02 completa, #6).
- TOTP (HU-10). La columna `totp_secreto_cifrado` se crea **NULL** en esta HU (ver Supuestos).
- Recortes de ADR-0001: sin bloqueo por intentos, sin rate limit y sin CSRF double-submit. Las columnas `intentos_fallidos` y `bloqueado_hasta` se crean según el readme §3, pero no se usan.

## Criterios de aceptación
```gherkin
Característica: Inicio de sesión

  Escenario: Login exitoso de un usuario con una empresa
    Dado que estoy en "/login"
    Cuando ingreso el RUT "12.345.678-5" y la contraseña "Austral2026!"
    Y presiono "Ingresar"
    Entonces veo el inicio del portal con "Ana Delegada" y "Inversiones Los Robles SpA" en la cabecera
    Y el menú muestra "Registrar", "Liberar" y "Consultar"
    Y el menú no muestra "Firmar"

  Escenario: El RUT se acepta con o sin puntos
    Cuando ingreso el RUT "12345678-5" y la contraseña correcta
    Entonces inicio sesión igual que con "12.345.678-5"
    # El DV "k"/"K" se cubre con tests unitarios y del BFF con un RUT sintético
    # (ningún usuario semilla tiene DV K)

  Escenario: RUT inválido (validación en el frontend)
    Cuando ingreso el RUT "12.345.678-9"
    Entonces se muestra "RUT inválido" junto al campo
    Y el botón "Ingresar" queda deshabilitado

  Escenario: Credenciales incorrectas
    Cuando ingreso el RUT "12.345.678-5" y la contraseña "otra"
    Entonces se muestra "RUT o contraseña incorrectos"
    Y la API responde 401 con el código "CREDENCIALES_INVALIDAS"

  Escenario: RUT válido pero inexistente
    Cuando ingreso el RUT "11.111.111-1" y cualquier contraseña
    Entonces se muestra el mismo mensaje "RUT o contraseña incorrectos"

  Escenario: Usuario multiempresa (HU-02 mínima)
    Cuando "Elena Apoderada" (18.765.432-7) inicia sesión
    Entonces su empresa activa es "Comercial Pacífico Ltda." (la primera por razón social)
    Y el menú muestra "Registrar" y "Consultar"

  Escenario: Acceso sin sesión
    Dado que no he iniciado sesión
    Cuando navego a "/registro"
    Entonces se me redirige a "/login"
    Y "GET /api/v1/sesion" responde 401 "NO_AUTENTICADO"

  Escenario: Ruta sin funcionalidad
    Dado que "Ana Delegada" inició sesión
    Cuando navego a "/firma"
    Entonces se me redirige al inicio

  Escenario: Cerrar sesión
    Dado que inicié sesión
    Cuando presiono "Cerrar sesión"
    Entonces vuelvo a "/login"
    Y "GET /api/v1/sesion" responde 401

  Escenario: Sesión expirada por inactividad
    Dado que inicié sesión hace más de 15 minutos sin actividad
    Cuando hago cualquier petición a la API
    Entonces responde 401 "NO_AUTENTICADO"

  Escenario: La cookie de sesión no es accesible desde JavaScript
    Entonces la cookie "TAV_SESSION" es HttpOnly y SameSite=Strict
    Y "document.cookie" no la contiene

  Escenario: Los microservicios rechazan llamadas sin JWT interno
    Cuando se llama a "POST /usuarios/autenticar" de ms-usuarios sin el JWT interno
    Entonces responde 401
    Y "/actuator/health" sigue respondiendo sin token
```

## Diseño por capa
### Base de datos: `usuarios` (TAV-DB-02)
- `V2__usuarios.sql`: las tablas `usuario`, `empresa`, `usuario_empresa`, `funcionalidad` y `usuario_empresa_funcionalidad`, según el readme §3.
  - Incluye el trigger "FIRMAR solo si APODERADO".
  - Diferencia con el readme: `totp_secreto_cifrado` se crea NULL (ver Supuestos).
- `db/seed/V1000__semilla_usuarios.sql` (perfiles local y demo):
  - los 6 usuarios y 2 empresas del readme §1.4, con sus funcionalidades;
  - el hash bcrypt de `Austral2026!` precalculado (coste 12).

### ms-usuarios (TAV-BE-01)
- **Dominio:**
  - `Rut`: value object con módulo 11 y normalización `12345678-5` (K mayúscula);
  - `Usuario`, `EmpresaDelUsuario(empresaId, rut, razonSocial, tipo, funcionalidades)`, `Funcionalidad` (enum) y `TipoUsuario` (enum).
- **Casos de uso:**
  - `AutenticarUseCase(rut, password)` → `UsuarioAutenticado(id, rut, nombre)`, o la excepción `CredencialesInvalidas`. Es la misma excepción para usuario inexistente, inactivo o contraseña errónea, y en todos los casos se ejecuta un bcrypt *dummy* para no revelar por tiempo si el RUT existe.
  - `ListarEmpresasUseCase(usuarioId)`: devuelve solo las relaciones y empresas activas, ordenadas por razón social.
- **Puertos out:** `UsuarioRepositoryPort` y `PasswordHasherPort` (bcrypt con `spring-security-crypto`, **sin** Spring Security web).
- **Endpoints** (readme §2.2):
  - `POST /usuarios/autenticar {rut, password}` → `200 {id, rut, nombre}` | `401 CREDENCIALES_INVALIDAS` | `400 SOLICITUD_INVALIDA`;
  - `GET /usuarios/{id}/empresas` → `200 [{empresaId, rut, razonSocial, tipo, funcionalidades[]}]`.
    - Solo acepta el `{id}` igual al `usuarioId` del JWT interno; si no coincide, o si es un token de servicio sin usuario → 403 `ACCESO_DENEGADO` (nunca 500).
    - `{id}` que no es UUID → 400.
  - Password de más de 72 bytes → 400 antes de llamar a bcrypt, que lanzaría `IllegalArgumentException`.

### JWT interno (TAV-BE-02)
- **Claims:** `iss=tav-bff`, `aud=tav-servicios`, `exp` = 60 s, `sub` = `usuarioId`, `rut`, `empresaId`, `tipo` y `funcionalidades`.
  - Para `autenticar` todavía no hay usuario: el BFF firma un token **de servicio** (`sub=bff`, sin contexto de usuario). **Solo** `POST /usuarios/autenticar` acepta tokens de servicio; cualquier otro endpoint exige un contexto de usuario → 403 `ACCESO_DENEGADO`.
  - Algoritmo fijo HS256, con `alg:none` y otros algoritmos rechazados.
  - Tolerancia de reloj de 5 s: Nimbus usa 60 s por defecto y se reduce explícitamente.
  - Los secretos de sesión e interno deben ser distintos: el BFF lo valida al arrancar. La cookie de sesión usa `iss=tav-portal`, para que un JWT interno nunca valga como sesión y viceversa.
- **En los servicios:** un nuevo módulo Maven `services/tav-comun` (en la spec se llamó `tav-seguridad-interna`; se renombró porque también incluye el manejo de errores RFC 7807, ver ADR-0003), una librería común con:
  - un filtro servlet que valida firma, `iss`, `aud` y `exp` (`JWT_INTERNO_SECRET`) y expone el `ContextoUsuario` en un request-scope holder;
  - la excepción, por coincidencia exacta, para `/actuator/health` y `/actuator/health/liveness|readiness`. Cualquier otra ruta de actuator o variante (`/actuator/healthx`, `..`) exige token;
  - si falta el token o no es válido → 401 problem+json.

  Librería JWT: `com.nimbusds:nimbus-jose-jwt`. Se aplica a los 6 servicios para que la regla quede uniforme desde ya.
  - **ADR-0003** registra la librería común y el token de servicio. Hay que actualizar el readme §2.3 y §2.5 y `services/CLAUDE.md`, que hoy ubica el filtro en el `config` de cada servicio.
- **En el BFF:** `jsonwebtoken`, con un helper `firmarJwtInterno(contexto?)` usado por todos los clientes.

### BFF (TAV-BFF-01)
- `POST /api/v1/auth/login {rut, password}`:
  1. `zod` valida y normaliza el RUT (módulo 11 en `domain/rut.ts`).
  2. Llama a `ms-usuarios` para autenticar y obtener las empresas.
  3. Fija la empresa activa (la primera) y emite la cookie `TAV_SESSION` (nombre del readme §4).
  4. Responde `200 SesionResponse`.
- `SesionResponse = {usuario: {id, rut, nombre}, empresaActiva: {id, rut, razonSocial, tipo, funcionalidades[]}, empresas: [{id, rut, razonSocial}]}`.
- **Claims de la cookie:** `usuarioId`, `rut`, `nombre`, `empresaId`, `tipo` y `funcionalidades`. La sesión no tiene estado: no hay store.
- `POST /api/v1/auth/logout` → 204 y borra la cookie.
- `GET /api/v1/sesion` → 200 `SesionResponse`, o 401 `NO_AUTENTICADO`.
- **Middlewares:**
  - `sesion`: verifica la cookie y la reemite con `exp` = ahora + 15 min (ventana deslizante);
  - `requiereSesion`;
  - `autorizar(funcionalidad)`: se deja listo para HU-03.
- **Errores:**
  - usuario sin ninguna empresa activa → 403 `SIN_EMPRESAS`, **solo con la contraseña correcta**; con una contraseña errónea, siempre 401 genérico;
  - `ms-usuarios` caído o con timeout en cualquiera de las 2 llamadas → 503 `SERVICIO_NO_DISPONIBLE`, **sin Set-Cookie**;
  - JSON mal formado, password vacía o de más de 72 bytes → 400 `SOLICITUD_INVALIDA` con `errores[]`.
- **Comportamiento de la sesión:**
  - el logout emite un único `Set-Cookie` con `Max-Age=0` (mismos `Path` y flags), y el middleware de sesión no la reemite después;
  - es idempotente: sin sesión responde 204;
  - un login con una sesión activa reemplaza la cookie.
- Las fechas de la sesión usan el reloj inyectable (`domain/reloj.ts`), también al verificar (`clockTimestamp`), para que los tests de expiración no dependan de la hora real.
- `GET /api/v1/salud` (el detalle de los servicios) pasa a **requerir sesión**. `GET /api/v1/salud/vivo` sigue público para el healthcheck.
- **Nuevas variables:** `JWT_SESION_SECRET`, `JWT_INTERNO_SECRET` y `COOKIE_SECURE` (`false` en local).

### Frontend (TAV-FE-01, TAV-FE-02)
- `core/auth/SesionService`: signal `sesion`, y los métodos `login()`, `logout()` y `cargar()`. Este último se ejecuta con `provideAppInitializer` y `GET /sesion`.
- **Guards:**
  - `sesionGuard`: sin sesión, redirige a `/login`;
  - `funcionalidadGuard(f)`: sin la funcionalidad, redirige a `/`.
- **Interceptores:**
  - `withCredentials` y `X-Correlation-Id`;
  - en un 401, limpiar la sesión y redirigir a `/login`, **excepto** en `/auth/login` (muestra el mensaje genérico) y en el `GET /sesion` inicial (sin bucle de redirección).
- `features/auth/login`: Reactive Form tipado con `rutValidator` (`shared/validators`) y un mensaje genérico para el 401.
- **Layout autenticado:**
  - cabecera con el nombre, la empresa activa y "Cerrar sesión";
  - menú lateral generado desde las funcionalidades: `REGISTRAR`→Registrar, `FIRMAR`→Firmar, `LIBERAR`→Liberar, `CONSULTAR`→Consultar.
- **Rutas `/registro`, `/firma`, `/liberacion` y `/consulta`:** cada una con su `funcionalidadGuard`, apuntando a un componente "En construcción".
- La pantalla de estado de la plataforma (scaffold) pasa a `/estado`, protegida con `sesionGuard`.
- Usuario con empresa pero **sin funcionalidades**: entra con el menú vacío y el mensaje "No tiene funcionalidades habilitadas en esta empresa". La semilla no tiene ningún caso así; queda cubierto con un test del frontend.

## Contratos
Lo de "Diseño" + el formato de error RFC 7807 del readme §4.
- **Códigos nuevos:** `CREDENCIALES_INVALIDAS` (401), `NO_AUTENTICADO` (401), `SIN_EMPRESAS` (403), `SIN_FUNCIONALIDAD` (403), `ACCESO_DENEGADO` (403, entre servicios), `SOLICITUD_INVALIDA` (400), `SERVICIO_NO_DISPONIBLE` (503) y `TOKEN_INTERNO_INVALIDO` (401, entre servicios).
- Se agregan al readme §4 los endpoints `/auth/login`, `/auth/logout` y `/sesion`.

## Plan de tests
Revisado por el agente `analista-qa`. Sus hallazgos están incorporados.

| ID | Criterio / regla | Nivel | Test |
|---|---|---|---|
| T1 | RUT módulo 11: válido, inválido, `k`/`K`, con o sin puntos, ceros a la izquierda, espacios, sin guion, DV 0 y K. **Mismos vectores** en las 3 capas | unit ×3 | `RutTest` (Java), `rut.test.ts` (BFF), `rut.validator.spec.ts` (FE) |
| T2 | El BFF normaliza `k`→`K` antes de llamar a ms-usuarios (RUT sintético) | BFF | `auth.test.ts` (el servidor falso verifica el body) |
| T3 | Autenticar: OK / clave errónea / inexistente / inactivo → la misma excepción, y bcrypt se invoca **exactamente 1 vez** en todos los casos | unit | `AutenticarUseCaseTest` (spy de `PasswordHasherPort`) |
| T4 | Empresas: empresa inactiva excluida, relación inactiva excluida, orden por razón social | unit + integ | `ListarEmpresasUseCaseTest`, `UsuariosControllerIT` |
| T5 | Migración + semilla (6 usuarios, 2 empresas, funcionalidades) + trigger FIRMAR solo APODERADO | integ | `UsuariosControllerIT` (semilla y triggers en ambos sentidos) |
| T6 | JWT interno: sin Bearer, firma con otra clave, `alg:none`, `iss`/`aud` erróneos, sin `exp`, expirado (−61 s y −6 s con tolerancia de 5 s) → 401 `TOKEN_INTERNO_INVALIDO` | unit/integ | `JwtInternoTest`, `FiltroJwtInternoTest` (tav-comun) + `*ApplicationIT` de cada servicio (401 sin token) |
| T7 | Health sin token → 200; `/actuator/info`, `/actuator/healthx` y variantes con `..` → 401/404 | unit | `FiltroJwtInternoTest` |
| T8 | Token de servicio en `/empresas` → 403 (no 500); IDOR (Ana pide las de Elena) → 403; `{id}` no UUID → 400 | integ | `UsuariosControllerIT` |
| T9 | Password de más de 72 bytes o vacía → 400 (Java y BFF) | integ + BFF | `UsuariosControllerIT` (`validaRutPasswordYCuerpo`), `auth.test.ts` |
| T10 | Login OK: `Set-Cookie` `TAV_SESSION; HttpOnly; SameSite=Strict; Path=/`, sin `Domain`, `Secure` según config; body `SesionResponse` | BFF | `auth.test.ts` |
| T11 | 401 genérico (clave errónea o inexistente). `SIN_EMPRESAS` solo con la clave correcta | BFF | `auth.test.ts` |
| T12 | 503 en `autenticar` o en `/empresas` (500 o timeout) → **sin** `Set-Cookie` | BFF | `auth.test.ts` |
| T13 | JSON roto / tipos erróneos → 400 problem+json (nunca HTML) | BFF | `auth.test.ts` |
| T14 | Sesión deslizante con reloj inyectable: peticiones a t+14 y t+28 → 200; sin actividad hasta t+28+15:01 → 401; tope de 8 h | BFF | `sesion.test.ts` |
| T15 | Cookie manipulada: firma alterada, `alg:none`, expirada, **JWT interno usado como cookie** → 401 `NO_AUTENTICADO` | BFF | `sesion.test.ts` |
| T16 | Logout: un único `Set-Cookie` `Max-Age=0` sin reemisión; idempotente | BFF | `auth.test.ts` |
| T17 | `autorizar('FIRMAR')` con la sesión de Ana → 403 `SIN_FUNCIONALIDAD` (RN-07 en el BFF; en ms-usuarios no aplica) | BFF | `autorizar.test.ts` |
| T18 | Formulario: un RUT inválido deshabilita "Ingresar"; un 401 muestra el mensaje genérico sin redirigir | FE | `login.spec.ts` |
| T19 | Guards: sin sesión → `/login`; sin funcionalidad → `/`; sin bucle con el 401 inicial | FE | `core/auth/guards.spec.ts`, `core/http/interceptores.spec.ts` |
| T20 | Menú perfilado (Ana sin Firmar; Elena → Comercial Pacífico; sin funcionalidades → mensaje) | FE | `layout.spec.ts` |
| T21 | Escenario feliz de Ana + `document.cookie` sin `TAV_SESSION` + logout | E2E | `frontend/e2e/login.spec.ts` (Playwright, local) |

## Tickets (orden)
1. TAV-DB-02: migración y semilla de `usuarios`.
2. TAV-BE-02 (servicios): librería `tav-comun` + aplicarla a los 6 servicios + ADR-0003.
3. TAV-BE-01: autenticar + empresas en ms-usuarios.
4. TAV-BFF-01: auth, sesión, JWT interno, middlewares y `/salud` con sesión.
5. TAV-FE-01 + TAV-FE-02: login, layout, guards, menú y `/estado` protegida.
6. E2E de login (inaugura Playwright en `frontend/e2e`).
7. **Readme y harness:**
   - readme §4: endpoints de auth y códigos de error;
   - readme §3: nota sobre la columna TOTP;
   - readme §1.4: variables nuevas;
   - readme §2.3 y §2.5: librería común y token de servicio;
   - recortes de ADR-0001 aplicados en §2.2 (rate limit, bloqueo), §2.5 (CSRF, bloqueo) y §4 (`X-XSRF-TOKEN`);
   - `bff/CLAUDE.md` (nombre de la cookie) y `services/CLAUDE.md` (ubicación del filtro).

## Decisiones técnicas tomadas (objetables)
- La cookie se llama `TAV_SESSION`, como en el readme §4, que es la fuente de verdad; el `tav_sesion` de `bff/CLAUDE.md` se corrige.
- El token de servicio solo vale para `POST /usuarios/autenticar`.
- `SIN_EMPRESAS` solo se devuelve con la contraseña correcta, para no permitir enumerar usuarios.
- El DV `K` se prueba con un RUT sintético (sin agregar un usuario semilla).
- El detalle de salud (`/api/v1/salud` y la pantalla `/estado`) requiere sesión.
- Un usuario sin funcionalidades entra con el menú vacío y un mensaje.

## Decisiones aprobadas por Marco (puerta 1, 2026-12-13)
Marco aprobó las 5 propuestas sin observaciones:

1. **Empresa activa = la primera en orden alfabético por razón social.** Para Elena sería Comercial Pacífico. **Aprobado.**
2. **Sesión sin estado:**
   - después del logout, una cookie copiada seguiría valiendo hasta 15 min;
   - los permisos revocados en la BD se aplican en el próximo login (tope absoluto de 8 h).

   Se **acepta y documenta**: una lista de revocación requiere estado (Redis o BD) y no aporta a la demo. **Aprobado.**
3. **Las opciones del menú cuyas HU aún no existen llevan a "En construcción"** (así se ve el perfilamiento). **Aprobado.**
4. **Usuario sin empresas activas:** se rechaza el login con 403 "Su usuario no tiene empresas habilitadas". **Aprobado.**
5. **`totp_secreto_cifrado` queda NULL hasta HU-10.** Motivo: la semilla cifrada depende de `TOTP_CIPHER_KEY`, que es aleatoria por instalación; en HU-10, `ms-usuarios` (perfil demo) cifrará las semillas al arrancar. Es un cambio menor respecto del readme §3. **Aprobado.**
