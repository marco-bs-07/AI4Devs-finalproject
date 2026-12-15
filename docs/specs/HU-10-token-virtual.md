# HU-10 · Token virtual (pantalla web)
Issue: #8 · Rama: `hu-10-token-virtual` · Reglas: RN-15 · Depende de: HU-01 (sesión, JWT interno, ms-usuarios)

## Alcance
**Entra:**
- **ms-usuarios:**
  - generación y validación de TOTP (RFC 6238: 6 dígitos, pasos de 30 s, ventana ±1) con **antirreplay**;
  - las semillas se guardan cifradas con AES-256-GCM (`TOTP_CIPHER_KEY`) y se **aprovisionan al arrancar** con los perfiles local o demo;
  - `GET /usuarios/{id}/totp/actual`, que **solo existe con el perfil `demo`**;
  - `POST /usuarios/{id}/totp/validar`, en todos los perfiles; lo usará HU-04.
- **BFF:** `GET /api/v1/token-virtual`, con sesión. Devuelve el código vigente **del propio usuario**, solo si es APODERADO en la empresa activa (decisiones 1 y 2).
- **frontend:** ruta `/token-virtual` dentro del portal, con la opción de menú "Token virtual" solo para apoderados. Muestra el código y la cuenta regresiva de 30 s, y se renueva solo.
- **docker-compose:** `TOTP_CIPHER_KEY` para ms-usuarios. Ya existe en `.env.example` y en `scripts/generar-env.sh`.
- **readme:** F8, §1.4, §2.2, §2.5, la tecnología de ms-usuarios y el backlog.

**No entra:**
- La CLI del token (recorte de ADR-0001).
- El uso de `validar` en la firma: el BFF y ms-operaciones lo conectan en HU-04. Aquí `validar` queda listo y probado en ms-usuarios.
- El bloqueo por intentos fallidos (recorte de ADR-0001).
- El enrolamiento o la rotación de semillas desde la UI: las semillas son de demo y las crea el arranque.

## Criterios de aceptación
Los del issue #8, ajustados a las decisiones de Marco, más los marcados como *propuestos*.

```gherkin
Característica: Token virtual

  Escenario: Un apoderado ve su clave dinámica
    Dado que "Carla Apoderada" inició sesión con la empresa activa Los Robles (APODERADO)
    Cuando abre "Token virtual" en el menú
    Entonces ve un código de 6 dígitos y los segundos que le quedan (1 a 30)
    Y cuando la cuenta llega a 0 el código se renueva sin recargar la página

  Escenario: El código mostrado sirve para firmar
    Dado el código que muestra el token virtual de Carla
    Cuando se valida con POST /usuarios/{id}/totp/validar
    Entonces es válido
    Y el mismo código validado por segunda vez es inválido (antirreplay, RN-15)

  Escenario: Ventana de tolerancia (propuesto)
    Entonces se acepta el código del paso anterior y el del siguiente (±30 s), y no el de ±2 pasos

  Escenario: Un delegado no tiene token (decisión 2)
    Dado que "Ana Delegada" inició sesión (DELEGADO)
    Entonces no ve "Token virtual" en el menú
    Y si navega a /token-virtual vuelve al inicio
    Y si invoca GET /api/v1/token-virtual recibe 403 SIN_FUNCIONALIDAD

  Escenario: Solo el propio código (decisión 1)
    Entonces la pantalla no permite elegir otro usuario
    Y ms-usuarios responde 403 si el {id} no es el del usuario del JWT interno

  Escenario: Sin sesión (propuesto)
    Cuando se invoca GET /api/v1/token-virtual sin sesión
    Entonces 401 NO_AUTENTICADO

  Escenario: Sin el perfil demo
    Cuando ms-usuarios no tiene el perfil demo
    Entonces GET /usuarios/{id}/totp/actual responde 404
    Y el BFF responde 404 TOKEN_VIRTUAL_NO_DISPONIBLE y la pantalla dice "El token virtual no está disponible en esta instalación"

  Escenario: Semillas cifradas (propuesto)
    Entonces totp_secreto_cifrado de cada usuario semilla no es NULL tras el arranque con local/demo
    Y no contiene la semilla en claro, y el texto cifrado cambia en cada instalación
    Y si TOTP_CIPHER_KEY cambia, el arranque vuelve a generar las semillas que ya no se pueden descifrar

  Escenario: Validación de la solicitud (propuesto)
    Cuando el código no tiene exactamente 6 dígitos → 400 {campo: "codigo", VALOR_INVALIDO | OBLIGATORIO}
    Y un usuario sin semilla → valido: false (nunca 500)
```

## Diseño por capa
### ms-usuarios (hexagonal)
- **domain** (solo JDK; `javax.crypto.Mac` es del JDK):
  - `Totp`: RFC 6238 con HMAC-SHA1, 6 dígitos y paso de 30 s.
    - `paso(Instant)`, `codigo(semilla, paso)`, `segundosRestantes(Instant)`;
    - `validar(semilla, codigo, ahora, ultimoPasoUsado)` → `Optional<Long>`, el paso aceptado. Busca en los pasos t-1, t y t+1 y exige un paso **mayor** que el último usado (antirreplay);
    - la comparación del código es de tiempo constante (`MessageDigest.isEqual`).
  - Se prueba con los **vectores oficiales del RFC 6238** (SHA-1).
  - Se usa el JDK en lugar de la librería `java-otp` que nombraba el readme: el algoritmo son unas 20 líneas, el dominio queda sin dependencias y no se agrega nada a Maven. Se actualiza el readme.
- **application:**
  - puertos:
    - `SemillaTotpRepositoryPort`: `semillaCifrada(id)`, `guardarSemilla(id, cifrada)` (también reinicia el último paso) y `registrarPaso(id, paso)`;
    - `CifradoPort`: `cifrar(texto, aad)` y `descifrar(cifrado, aad)`;
    - `GeneradorSemillaPort`: 20 bytes de `SecureRandom`.
  - casos de uso:
    - `CodigoActualUseCase`: devuelve `{codigo, segundosRestantes}`;
    - `ValidarTotpUseCase`: devuelve `valido` y, si es válido, registra el paso;
    - `AprovisionarSemillasUseCase`.
  - **Antirreplay atómico:** `registrarPaso` hace `UPDATE … SET totp_ultimo_paso = :p WHERE id = :id AND (totp_ultimo_paso IS NULL OR totp_ultimo_paso < :p)`. Si no actualiza ninguna fila, el código ya se usó, aunque lleguen dos validaciones a la vez.
- **infrastructure:**
  - `CifradoAesGcmAdapter`:
    - clave de `tav.totp.clave-cifrado`, 32 bytes en base64;
    - el servicio **no arranca** si la clave falta o no mide 32 bytes, igual que con el secreto del JWT;
    - IV aleatorio de 12 bytes antepuesto y tag de 128 bits;
    - el AAD es el `id` del usuario, así que la semilla de un usuario no sirve copiada a otro.
  - `AprovisionadorSemillas`: `@Profile({"local","demo"})`, al recibir `ApplicationReadyEvent`.
    - A cada usuario activo que es **APODERADO en al menos una empresa** (decisión 2) y cuya semilla es NULL o no se puede descifrar (por ejemplo, porque cambió la clave), le genera una semilla nueva y reinicia su último paso.
    - Ana (solo delegada) y los usuarios inactivos quedan sin semilla.
    - En el log, solo la cantidad.
  - **Clave de cifrado:** obligatoria en todos los perfiles. Se le recortan los espacios (por ejemplo, el `\r` de un archivo editado en Windows), se decodifica en base64 estándar y tiene que medir 32 bytes. Si no, el servicio no arranca, con un mensaje claro que no incluye la clave.
  - **Texto cifrado corrupto o truncado** (de menos de 12+16 bytes, o con un bit cambiado): da la excepción de dominio `SemillaIlegibleException`. Nunca da `ArrayIndexOutOfBounds` ni un 500.
  - web:
    - `TotpController`, en todos los perfiles: `POST /{id}/totp/validar`;
    - `TokenVirtualController`, con `@Profile("demo")`: `GET /{id}/totp/actual`. Sin el perfil demo, el bean no existe y la respuesta es 404 `RECURSO_NO_ENCONTRADO`.
  - **Autorización** en las dos rutas: `contexto.usuarioId == id`; si no, 403 `ACCESO_DENEGADO`. Para `actual`, además, `contexto.tipo == APODERADO`; si no, 403 (decisión 2, validada otra vez en el servicio).
  - **Logs:** nunca el código ni la semilla; solo `usuarioId` y si el código fue válido.
- **Migraciones:** no hacen falta. `totp_secreto_cifrado` y `totp_ultimo_paso` ya existen (V2, HU-01).

### bff
- `GET /api/v1/token-virtual`, con sesión **sin renovarla** (decisión 3): un middleware nuevo, `requiereSesionSinRenovar`, exige sesión pero no vuelve a emitir la cookie. Así, la pestaña del token no mantiene viva la sesión, y a los 15 min sin otra actividad el token recibe 401 y el usuario vuelve al login.
  - si `empresaActiva.tipo !== 'APODERADO'` → 403 `SIN_FUNCIONALIDAD`;
  - si no, `usuariosClient.totpActual(sesión)` con el JWT interno **del usuario**. Lleva el contexto completo de la empresa activa (`tipo`, `empresaId`, `empresaRut` y `funcionalidades`), porque ms-usuarios vuelve a validar `tipo`. No se usa el token de servicio ni se toca la lista fail-closed.
- **Respuesta:** `200 {codigo, segundosRestantes}`, con `Cache-Control: no-store`.
- **Errores de ms-usuarios:** un 404 con `codigo: RECURSO_NO_ENCONTRADO` (la ruta no existe sin el perfil demo) → 404 `TOKEN_VIRTUAL_NO_DISPONIBLE`. Cualquier otra respuesta (otro 404, 409, 400, 403, 5xx), un timeout o un cuerpo inválido → 503.
- **Logs:** el código nunca se registra; se agrega `res.body.codigo` a la redacción de pino como defensa.

### frontend
- Ruta `token-virtual` dentro del layout (con sesión), protegida con `apoderadoGuard`: si el usuario no es APODERADO en la empresa activa, vuelve al inicio.
- En `menu.ts`, la opción "Token virtual" usa una condición por tipo de usuario en lugar de una funcionalidad.
- Componente `TokenVirtual` (OnPush, Signals):
  - muestra el código en grupos de 3 (`482 913`), los segundos que quedan y una barra de progreso;
  - el contador se calcula contra un **instante límite** (`Date.now()` + `segundosRestantes`), no descontando ticks, así que no se desfasa. Un intervalo de 1 s actualiza la vista; al llegar a 0, vuelve a pedir el código. Se limpia con `DestroyRef`;
  - nunca hay dos peticiones a la vez. Si el servidor devuelve el mismo código con 1 s, se muestra y se vuelve a pedir al vencer, sin entrar en un bucle;
  - al volver a la pestaña (`visibilitychange`), pide el código de nuevo;
  - con 401 se detiene, y el interceptor existente lleva a `/login`;
  - con 404 muestra "El token virtual no está disponible en esta instalación"; con 503, un error con reintento;
  - textos: título "Token virtual" y la etiqueta "Clave dinámica", la misma palabra del modal de firma.

## Contratos
**ms-usuarios (internos)**

| Método y ruta | Request | Respuesta OK | Errores |
|---|---|---|---|
| `GET /usuarios/{id}/totp/actual` (solo perfil `demo`) | — | `200 {codigo: "482913", segundosRestantes: 1..30}`; `codigo` es un string, así que conserva los ceros a la izquierda | 403 `ACCESO_DENEGADO` (otro usuario o no APODERADO) · 404 `RECURSO_NO_ENCONTRADO` sin el perfil demo · 409 `TOTP_NO_CONFIGURADO` (usuario sin semilla o inexistente) · 400 (`{id}` no UUID) · 401 |
| `POST /usuarios/{id}/totp/validar` | `{codigo: "^[0-9]{6}$"}` | `200 {valido: true\|false}` | 400 `codigo` · 403 `ACCESO_DENEGADO` · 401 |

`validar` responde `valido: false` con 200 y no con 401, porque es una respuesta de negocio del servicio. El BFF la convertirá en 401 `TOTP_INVALIDO` en HU-04 (readme §4).

**BFF**

| Método y ruta | Respuesta OK | Errores |
|---|---|---|
| `GET /api/v1/token-virtual` | `200 {codigo, segundosRestantes}` · `Cache-Control: no-store` | 401 `NO_AUTENTICADO` · 403 `SIN_FUNCIONALIDAD` · 404 `TOKEN_VIRTUAL_NO_DISPONIBLE` · 503 |

## Plan de tests
| Criterio / regla | Nivel | Test |
|---|---|---|
| T1 · RFC 6238: los vectores oficiales SHA-1 (T = 59, 1111111109, 1111111111, 1234567890, 2000000000, 20000000000), truncados a 6 dígitos | unit | `TotpTest` |
| T2 · `segundosRestantes`: 30 en el inicio del paso, 1 en el último segundo | unit | `TotpTest` |
| T3 · Ventana: t-1, t y t+1 válidos; t±2 inválido; código erróneo inválido | unit | `TotpTest` |
| T4 · Antirreplay: un paso ≤ al último usado es inválido; si el código de t+1 ya se usó, el de t es inválido | unit | `TotpTest` |
| T5 · Casos de uso con puertos en memoria: válido registra el paso; inválido no lo registra; sin semilla → `valido: false`; semilla que no se descifra → `valido: false` | unit | `TotpUseCasesTest` (Validar, CodigoActual) |
| T6 · Aprovisionamiento: genera para NULL y para semillas que no se descifran; no toca las válidas; reinicia el último paso | unit | `TotpUseCasesTest` (Aprovisionar) |
| T7 · AES-GCM: ida y vuelta; el texto cifrado es distinto cada vez (IV aleatorio); con otro AAD (otro usuario) o con otra clave falla; una clave de ≠ 32 bytes o vacía impide arrancar | unit | `CifradoAesGcmAdapterTest` |
| T8 · Con PostgreSQL y el perfil demo: `actual` → `validar` es válido; repetir es inválido; `totp_ultimo_paso` se guarda | integ | `TotpControllerIT` |
| T9 · Las semillas existen tras el arranque, cifradas (≠ texto plano y de 12+20+16 bytes) | integ | `TotpControllerIT` |
| T10 · Autorización: otro `{id}` → 403; `actual` con un DELEGADO → 403; sin token → 401; token de servicio → 403 | integ | `TotpControllerIT` |
| T11 · 400: código de 5 o 7 dígitos, con letras, vacío o ausente | integ | `TotpControllerIT` |
| T12 · Antirreplay concurrente: 2 validaciones simultáneas del mismo código → una válida | integ | `TotpControllerIT` |
| T13 · Sin el perfil demo: `actual` → 404; `validar` sigue existiendo | integ | `TotpSinPerfilDemoIT`, `MsUsuariosApplicationIT` |
| T14 · BFF: con sesión de Carla → 200 y `no-store`, con el JWT de usuario hacia ms-usuarios; Ana → 403 sin llamar al servicio; sin sesión → 401; 404 del servicio → 404 `TOKEN_VIRTUAL_NO_DISPONIBLE`; 5xx, timeout o cuerpo inválido → 503 | unit (supertest) | `tokenVirtual.test.ts`, `usuariosClient.test.ts` |
| T15 · Frontend: muestra el código agrupado y los segundos; con fake timers, al llegar a 0 vuelve a pedir el código; 404 → mensaje; el menú muestra "Token virtual" solo a los apoderados; el guard redirige a Ana | unit | `token-virtual.spec.ts`, `layout.spec.ts`, `guards.spec.ts` |
| T16 · E2E: Carla entra, abre "Token virtual" y ve 6 dígitos (solo el escenario feliz; el caso de Ana está en T15) | e2e | `e2e/token-virtual.spec.ts` |
| T17 · Análisis QA: vectores con ceros a la izquierda (`081804`, `050471`, `005924`); `segundosRestantes` con milisegundos (siempre 1..30); paso > 2^31; usar t y después t-1 → inválido, t+1 → válido | unit | `TotpTest` |
| T18 · Cifrado: texto corrupto o corto → excepción controlada; clave de 31 o 33 bytes, base64 inválido → no arranca; clave con `\r\n` al final → se recorta | unit | `CifradoAesGcmAdapterTest` |
| T19 · Aprovisionamiento: dos ejecuciones dan semillas y textos cifrados distintos; el texto cifrado no contiene la semilla en claro; ignora los inactivos y a los que no son apoderados (Ana sin semilla) | unit + integ | `CifradoAesGcmAdapterTest`, `TotpControllerIT` |
| T20 · La semilla de Carla copiada a Bruno no sirve (AAD) → `valido: false` | integ | `TotpControllerIT` |
| T21 · Concurrencia con t y t+1 a la vez: nunca quedan los dos inválidos | integ | `TotpControllerIT` |
| T22 · Perfil `local` sin demo: se aprovisionan semillas, `actual` → 404 con un JWT válido y `validar` existe. Sin perfiles: sin semillas y `validar` → `valido: false` | integ | `TotpSinPerfilDemoIT`, `MsUsuariosApplicationIT` |
| T23 · 400 de borde: `"000000"` es válido; con espacio, con dígitos Unicode, vacío o ausente → 400; `{id}` no UUID → 400; usuario inexistente → `validar` `false` y `actual` 409 | integ | `TotpControllerIT` |
| T24 · Logs: el código y la semilla no aparecen nunca (ms-usuarios con `OutputCaptureExtension`; BFF con la redacción de pino) | integ + BFF | `TotpControllerIT`, `tokenVirtual.test.ts` |
| T25 · BFF: el JWT enviado lleva `sub`, `tipo=APODERADO` y `empresaId`; la ruta **no** emite `Set-Cookie` (decisión 3), y las demás rutas sí; solo un 404 `RECURSO_NO_ENCONTRADO` → 404 | BFF | `tokenVirtual.test.ts`, `usuariosClient.test.ts` |
| T26 · Frontend: deriva (saltar 90 s de golpe con fake timers) → vuelve a pedir; mismo código con 1 s → sin bucle; petición lenta → sin duplicados; 503 → "Reintentar"; `081804` → `081 804`; Elena con Pacífico → el guard la saca | unit | `token-virtual.spec.ts`, `guards.spec.ts` |
| T27 · Los IT existentes de ms-usuarios siguen en verde con la clave nueva en la configuración de test | integ | `MsUsuariosApplicationIT`, `UsuariosControllerIT` |

## Tickets
1. **TAV-BE-10a** · ms-usuarios: dominio `Totp` y casos de uso, con sus tests unitarios.
2. **TAV-BE-10b** · ms-usuarios: cifrado AES-GCM, aprovisionamiento, persistencia, controllers, configuración e IT. Compose: `TOTP_CIPHER_KEY`.
3. **TAV-BFF-07** · BFF: `GET /api/v1/token-virtual`, cliente y tests.
4. **TAV-FE-07** · frontend: ruta, guard, menú, componente, tests y E2E.
5. **TAV-DOC** · readme:
   - F8;
   - §1.4 (token virtual y variables);
   - §2.2 (contratos y tecnología de ms-usuarios);
   - §2.5;
   - §3 (comentario "NULL hasta HU-10");
   - §4: `GET /api/v1/token-virtual` y los códigos `TOKEN_VIRTUAL_NO_DISPONIBLE` y `TOTP_NO_CONFIGURADO`, y `ACCESO_DENEGADO` con el caso "no APODERADO";
   - la línea del portal en §0.4 y los diagramas que dicen "TOTP (HU-04)";
   - backlog.

## Dudas y supuestos
**Decisiones de Marco (2026-12-14, antes de la puerta 1):**
1. **Con sesión, solo el propio código.** Marco eligió esta opción, en lugar de la recomendada (pantalla sin sesión eligiendo el usuario, como decían el readme y el issue). El token es personal y solo se ve el del usuario conectado. Para firmar como Diego hay que entrar como Diego. Se corrigen el readme ("elegir el usuario") y el alcance del issue.
2. **Solo para apoderados.** Ana (delegada) no tiene token.

**Decisiones de Marco (puerta 1, 2026-12-14):**
3. **El token no renueva la sesión.** La ruta exige sesión pero no extiende la ventana de 15 min (readme §2.5): con la pestaña abierta, la sesión caduca igual por inactividad.
4. **"Apoderado" se evalúa en la empresa activa,** como la regla de firma (RN-08). Elena, cuya empresa activa es Comercial Pacífico (delegada) mientras no exista el selector de HU-02, no ve el token; tampoco podría firmar en Los Robles. Ms-usuarios, en cambio, aprovisiona la semilla a quien es apoderado en **alguna** empresa, para que el token funcione cuando exista el selector.

**Para HU-04 (contrato de `validar`):**
- `validar` lo llama el **BFF** (readme §2.2). ms-operaciones no vuelve a validar el TOTP: vuelve a validar la funcionalidad y el tipo APODERADO con el JWT interno, como en el resto de las rutas.
- El BFF valida el formato del lote y la funcionalidad **antes** de consumir el código, para que un lote mal formado no gaste el TOTP.
- El interceptor del frontend que cierra la sesión ante un 401 debe exceptuar `TOTP_INVALIDO`.
- Tras una firma, el mismo código ya no sirve (antirreplay): hay que esperar al siguiente, hasta 30 s. HU-04 decidirá cómo informarlo.

**Supuestos técnicos:**
- Las semillas se aprovisionan al arrancar con local o demo, porque `TOTP_CIPHER_KEY` es aleatoria en cada instalación (readme §3). Si la clave cambia, las semillas que ya no se pueden descifrar se regeneran. Es solo para la demo: un banco real enrolaría las semillas.
- Con el perfil por defecto del compose (`local,demo`), el token está disponible.
- `totp/actual` con un usuario sin semilla o inexistente → 409 `TOTP_NO_CONFIGURADO`.
- `codigo` como número JSON (`123456`): Jackson lo convierte a texto y se valida como string. Se acepta.
- "El texto cifrado cambia en cada instalación" se prueba así: dos aprovisionamientos dan semillas y textos cifrados distintos (T19).
- Ventana ±1: un código vale hasta 90 s en el peor caso. Es lo que fija el readme §2.5.
