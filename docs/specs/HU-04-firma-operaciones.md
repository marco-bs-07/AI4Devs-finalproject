# HU-04 · Firmar operaciones (individual o lote)
Issue: #9 · Rama: `hu-04-firma-operaciones` · Reglas: RN-07 a RN-15 (y RN-16 aplicada a la firma, decisión 1) · Depende de: HU-03 (registro), HU-10 (`totp/validar`), HU-12b (sim-firmas-poderes)

## Alcance
**Entra:**
- **ms-operaciones:**
  - `POST /operaciones/firmas`: firma en lote (1 a 10), cada operación en su propia transacción y evaluada contra sim-firmas-poderes;
  - `GET /operaciones/bandeja-firma`: las operaciones firmables ahora que el usuario aún no firmó, sin filtrar por sus poderes (decisiones 1 y 2; confirmado por Marco en la revisión adversarial);
  - tabla `firma` (V4) y semilla de 4 operaciones de Los Robles (decisión 3).
- **BFF:**
  - `POST /api/v1/operaciones/firmas`: valida la funcionalidad y el tipo, después el formato del lote, después el TOTP (ms-usuarios, HU-10), y solo entonces llama a ms-operaciones;
  - `GET /api/v1/operaciones/bandeja-firma`.
- **frontend:** la bandeja de firma `/firma` (reemplaza la página "en construcción"), el diálogo de la clave dinámica y el resultado por operación.
- **docker-compose:** URL de sim-firmas-poderes para ms-operaciones.
- **readme:** F3, §2.2, §3 (`firma`), §4 (bandeja y firma), estado de implementación y backlog.

**No entra:**
- La liberación (HU-05), la consulta y el detalle con el historial (HU-06), la anulación (HU-07) y la caducidad (HU-08).
- `GET /operaciones?estado=` genérico: es de la consulta (HU-06). La bandeja usa una ruta propia.
- El selector de empresa (HU-02 completa): la empresa activa sigue siendo la primera.

## Criterios de aceptación
Los Gherkin del readme §5 (HU-04), con los antecedentes de la cuenta `0011223344`:

| grupo | tipo | límite | miembros |
|---|---|---|---|
| Gerencia General | INDIVIDUAL | 50.000.000 | Bruno |
| Directorio | CONJUNTO | 500.000.000 | Carla, Diego |
| Jefatura | INDIVIDUAL | 5.000.000 | Elena |

- **E1** · Firma individual que completa: Bruno firma $10M → `FIRMADA`, grupo "Gerencia General".
- **E2** · Firma conjunta en dos pasos: Carla firma $120M → `FIRMA_PARCIAL`; Diego la firma → `FIRMADA`, grupo "Directorio".
- **E3** · Monto excedido: Elena firma $10M → `MONTO_EXCEDIDO` y la operación sigue `REGISTRADA`.
- **E4** · Sin poderes: Felipe firma cualquier operación de la cuenta → `SIN_PODERES`.
- **E5** · Firma duplicada: Carla vuelve a firmar una que ya firmó → `FIRMA_DUPLICADA` y el estado no cambia.
- **E6** · Lote mixto: Carla firma $40M (ya firmada por Diego), $120M sin firmas y $800M → `FIRMA_COMPLETA`, `FIRMA_PARCIAL` y `RECHAZADA - MONTO_EXCEDIDO`; solo cambian las dos primeras.
- **E7** · Más de 10: la interfaz impide la undécima con "Máximo 10 operaciones por lote" y el backend rechaza el lote con `LOTE_INVALIDO`.
- **E8** · TOTP inválido: con un código incorrecto o ya usado se muestra "Clave dinámica inválida" y ninguna operación cambia.
- **E9** · Delegado: Ana no ve "Firmar" y, si invoca el endpoint, recibe 403 `SIN_FUNCIONALIDAD`.

Escenarios **propuestos** (de las decisiones de Marco y del ticket TAV-BE-04):

```gherkin
  Escenario: Operación con fecha de curse vencida (decisión 1)
    Dado una operación REGISTRADA con fecha de curse anterior a hoy
    Entonces no aparece en la bandeja de firma
    Y si se firma por API se rechaza con "ESTADO_INVALIDO" sin cambiar su estado

  Escenario: Fecha de hoy después del corte (decisión 1)
    Dado que son las 16:00 o más (hora de Chile)
    Y una operación REGISTRADA con fecha de curse de hoy
    Entonces no aparece en la bandeja de firma
    Y si se firma por API se rechaza con "CORTE_HORARIO" sin cambiar su estado

  Escenario: Las ya firmadas no aparecen (decisión 2)
    Dado que "Carla" firmó una operación que quedó en "FIRMA_PARCIAL"
    Entonces la operación no aparece en la bandeja de Carla
    Y sí aparece en la de Diego

  Escenario: Firmas simultáneas
    Cuando "Carla" y "Diego" firman a la vez la misma operación de $120.000.000
    Entonces la operación queda "FIRMADA" con 2 firmas

  Escenario: sim-firmas-poderes caído
    Cuando el simulador no responde
    Entonces cada operación del lote se informa con "SERVICIO_NO_DISPONIBLE" y ninguna cambia de estado

  Escenario: Operación de otra empresa o inexistente
    Entonces se informa "OPERACION_NO_ENCONTRADA" para esa operación, sin revelar si existe en otra empresa
```

## Diseño por capa
### ms-operaciones (hexagonal)
- **domain:**
  - `Firma` (record): `operacionId`, `usuarioId`, `rutFirmante`, `resultado` (`PARCIAL` | `COMPLETA`), `grupoCompletado`, `firmadoEn`.
  - `Operacion` gana `version`, `grupoFirmaCompleta` y las transiciones de firma:
    - `validarFirmable(usuarioId, firmasPrevias, ahoraEnChile)`, **en este orden** (el del ticket TAV-BE-04, con la fecha al final): estado REGISTRADA o FIRMA_PARCIAL (si no, `ESTADO_INVALIDO`) → usuario entre los firmantes (`FIRMA_DUPLICADA`) → fecha de curse anterior a hoy en Chile (`ESTADO_INVALIDO`, "La fecha de curse ya pasó") → hoy y desde las 16:00:00 (`CORTE_HORARIO`). Ninguno de estos rechazos llama al simulador;
    - `firmar(evaluacion, ...)` → nueva `Operacion` (FIRMA_PARCIAL, o FIRMADA con el grupo) + `Firma` + `EventoHistorial` `FIRMA`;
    - `rechazoDeFirma(codigo, ...)` → solo `EventoHistorial` `FIRMA_RECHAZADA` (estado anterior = nuevo, detalle = código). **Todo rechazo** de una operación existente se registra (decisión 4): `SIN_PODERES`, `MONTO_EXCEDIDO`, `FIRMA_DUPLICADA`, `ESTADO_INVALIDO`, `CORTE_HORARIO` y `SERVICIO_NO_DISPONIBLE`. `OPERACION_NO_ENCONTRADA` no, porque no hay operación (ni se revela una de otra empresa). Si el rechazo nace de un intento que falló en la base (conflicto o UNIQUE), el evento se escribe en una transacción nueva.
  - `ResultadoEvaluacion` (`SIN_PODERES`, `MONTO_EXCEDIDO`, `FIRMA_PARCIAL`, `FIRMA_COMPLETA`) y `EvaluacionPoderes(resultado, grupo)`.
  - `esFirmableEn(ahoraEnChile)`: la misma regla de fecha y corte, reutilizada por la bandeja.
- **application:**
  - puertos: `PoderesPort.evaluarFirma(cuenta, monto, rutFirmante, firmantesPrevios)`; `OperacionRepositoryPort` gana `buscar(id, empresaId)` (operación + firmas), `guardarFirma(...)` (con control de versión), `registrarEvento(...)` y `bandejaFirma(empresaId, usuarioId)`.
  - `FirmarLoteUseCase`:
    - autoriza `FIRMAR` y `tipo == APODERADO` (403 `SIN_FUNCIONALIDAD`);
    - cada ID, en su propia transacción (`TransactionTemplate`, `REQUIRES_NEW`): cargar por `id` y `empresaId` (si no, `OPERACION_NO_ENCONTRADA`) → `validarFirmable` → `PoderesPort` → guardar según el resultado;
    - **conflicto de versión** (otra firma ganó la carrera): se reintenta una vez releyendo la operación y sus firmas, y por eso se vuelve a evaluar con los firmantes nuevos. Si vuelve a fallar → `ESTADO_INVALIDO`. Una violación de `UNIQUE (operacion_id, usuario_id)` (el mismo usuario dos veces a la vez) → `FIRMA_DUPLICADA`;
    - **simulador caído:** tras la primera operación con `SERVICIO_NO_DISPONIBLE`, las siguientes del lote siguen pasando sus validaciones locales (no encontrada, estado, duplicada, fecha, corte), pero ya no llaman al simulador: si las pasan, se responden con `SERVICIO_NO_DISPONIBLE`. Así un lote de 10 no suma 10 timeouts (peor caso ≈ 3 s, bajo los 10 s del BFF);
    - un monto sobre el máximo del simulador no puede existir: el registro ya lo rechaza (`MONTO_INVALIDO` > 999.999.999.999.999, HU-03);
    - IDs repetidos en el lote → 400 `LOTE_INVALIDO` (el BFF ya lo filtra; aquí se vuelve a validar).
  - `BandejaFirmaUseCase`: misma autorización; REGISTRADA y FIRMA_PARCIAL de la empresa, firmables ahora (decisión 1) y **sin firma del usuario** (decisión 2), por fecha de curse y número.
- **infrastructure:**
  - `PoderesRestAdapter` con `LlamadaRemota` (`POST`, propaga el JWT interno y el correlation-id; timeouts connect 1 s / read 2 s). Un 200 con resultado desconocido, otro estado o cuerpo inválido → `SERVICIO_NO_DISPONIBLE`. Se agrega `post` a `LlamadaRemota`.
  - `FirmaJpaEntity`, `@Version` en `OperacionJpaEntity`; el adaptador de persistencia sigue el patrón de HU-03 (mensajes sin la fila de PostgreSQL).
  - `FirmasController`: `POST /operaciones/firmas`, `GET /operaciones/bandeja-firma`.
  - Config `tav.servicios.poderes.url: ${SIM_FIRMAS_PODERES_URL:http://sim-firmas-poderes:8085}`.
- **Migraciones:**
  - `V4__firma.sql`: tabla `firma` (§3.2) con `UNIQUE (operacion_id, usuario_id)`, `CHECK resultado`, FK a `operacion` e índice por operación.
  - `db/seed/V1000__semilla_operaciones.sql` (solo local/demo; decisión 3): 4 operaciones de Los Robles en la cuenta `0011223344`, registradas por Ana, con fecha de curse = **primer día hábil estrictamente posterior a hoy** (hora de Chile, `now() AT TIME ZONE 'America/Santiago'`): de lunes a viernes y fuera de los feriados 2026–2027 de ms-feriados (lista copiada en la semilla, porque ms-operaciones no lee ese schema). Siendo mañana o después, se pueden firmar a cualquier hora del primer día:
    - $10.000.000 REGISTRADA (E1, E3);
    - $40.000.000 FIRMA_PARCIAL, con la firma de Diego (E6);
    - $120.000.000 REGISTRADA (E2);
    - $800.000.000 REGISTRADA (E6).
    El historial lleva `REGISTRO` (y `FIRMA` en la de $40M). Las fechas son relativas al primer arranque: con el tiempo vencen y salen de la bandeja; `docker compose down -v` las regenera.

### bff
- `POST /api/v1/operaciones/firmas`, en este orden (lo pedido en HU-10 para no gastar el TOTP en vano):
  1. `autorizar('FIRMAR')` y `empresaActiva.tipo === 'APODERADO'` → 403 `SIN_FUNCIONALIDAD`;
  2. body con zod: `operacionIds` array de 1 a 10 UUID **sin repetidos** → si no, 400 `LOTE_INVALIDO` (`errores: [{campo: "operacionIds", ...}]`); `codigoTotp` `^[0-9]{6}$` → 400 `SOLICITUD_INVALIDA` (`codigoTotp`: `OBLIGATORIO` | `VALOR_INVALIDO`);
  3. `usuariosClient.validarTotp(contexto, codigo)` → `false` → 401 `TOTP_INVALIDO` ("Clave dinámica inválida") sin llamar a ms-operaciones; error → 503;
  4. `operacionesClient.firmar(contexto, ids)` → 200 con `resumen` y `resultados[]` (solo los campos del contrato).
- `GET /api/v1/operaciones/bandeja-firma`: mismo paso 1; responde la lista.
- Logs: se redacta `req.body.codigoTotp`.
- **Mensajes por operación** (`mensaje`, los genera ms-operaciones; el front los muestra tras "Rechazada:"):

| codigoError | mensaje |
|---|---|
| `SIN_PODERES` | No tiene poderes sobre la cuenta cargo |
| `MONTO_EXCEDIDO` | El monto excede el límite de sus poderes (readme §4) |
| `FIRMA_DUPLICADA` | Ya firmó esta operación |
| `ESTADO_INVALIDO` | La operación ya no admite firmas (o "La fecha de curse ya pasó") |
| `CORTE_HORARIO` | Después de las 16:00 no se firman operaciones con fecha de curse de hoy |
| `OPERACION_NO_ENCONTRADA` | Operación no encontrada |
| `SERVICIO_NO_DISPONIBLE` | No se pudo evaluar la firma; intente nuevamente |

### frontend
- Ruta `firma` con `funcionalidadGuard('FIRMAR')` y `apoderadoGuard`.
- `BandejaFirma` (OnPush, Signals):
  - tabla (N° Op., beneficiario, banco, cuenta cargo enmascarada, monto, fecha de curse, estado) con checkbox por fila y "Seleccionadas: n/10";
  - al intentar la undécima, el checkbox no se marca y aparece "Máximo 10 operaciones por lote";
  - vacía: "No hay operaciones por firmar";
  - botón "Firmar seleccionadas" → diálogo "Ingrese su clave dinámica" (6 dígitos, Cancelar / Confirmar). Con 401 `TOTP_INVALIDO`, el diálogo sigue abierto con "Clave dinámica inválida";
  - resultado: diálogo "Resultado de la firma" con una línea por operación, como el wireframe ("Firmada (grupo "X")", "Firma parcial (faltan firmas del grupo "X")", "Rechazada: <motivo>"); al aceptar se recarga la bandeja.
- El interceptor de 401 no cierra la sesión ante `codigo: TOTP_INVALIDO` (sí ante `NO_AUTENTICADO`).
- "Confirmar" se deshabilita con menos de 6 dígitos y mientras la petición está en curso (un doble click gastaría el TOTP con la segunda).
- Sin "seleccionar todas": la selección es por fila.

## Contratos
**ms-operaciones (internos)**

| Método y ruta | Request | Respuesta OK | Errores |
|---|---|---|---|
| `POST /operaciones/firmas` | `{operacionIds: [uuid] (1..10, sin repetidos)}` | `200 {resumen: {total, exitosas, rechazadas}, resultados: [{operacionId, numero, resultado: FIRMA_COMPLETA\|FIRMA_PARCIAL\|RECHAZADA, estado, grupo, codigoError, mensaje}]}` en el orden del request | 400 `LOTE_INVALIDO` · 403 `SIN_FUNCIONALIDAD` / `ACCESO_DENEGADO` · 401 |
| `GET /operaciones/bandeja-firma` | — | `200 [{id, numero, cuentaCargo, nombreBeneficiario, bancoAbonoNombre, monto, fechaCurse, estado}]` | 403 · 401 |

`codigoError` por operación: `SIN_PODERES`, `MONTO_EXCEDIDO`, `FIRMA_DUPLICADA`, `ESTADO_INVALIDO`, `CORTE_HORARIO`, `OPERACION_NO_ENCONTRADA`, `SERVICIO_NO_DISPONIBLE`. En los rechazos, `numero` y `estado` son los actuales (null si no se encontró). `exitosas` = FIRMA_COMPLETA + FIRMA_PARCIAL.

**BFF:** los mismos cuerpos, más `codigoTotp` en el request de la firma (readme §4, `LoteFirmaRequest`). Errores: 400 `LOTE_INVALIDO` / `SOLICITUD_INVALIDA`, 401 `NO_AUTENTICADO` / `TOTP_INVALIDO`, 403 `SIN_FUNCIONALIDAD`, 503.

## Plan de tests
| Criterio / regla | Nivel | Test |
|---|---|---|
| T1 · `validarFirmable`: estados, fecha vencida, hoy antes y desde las 16:00 (borde 15:59:59 / 16:00:00), duplicada | unit | `OperacionFirmaTest` |
| T2 · Transiciones: PARCIAL desde REGISTRADA y desde FIRMA_PARCIAL; COMPLETA guarda el grupo; rechazo sin cambiar estado ni versión | unit | `OperacionFirmaTest` |
| T3 · `FirmarLoteUseCase` con puertos en memoria: E1–E6, no encontrada, estado inválido, orden de resultados, resumen | unit | `FirmarLoteUseCaseTest` |
| T4 · Reintento ante conflicto de versión re-evalúa con los firmantes nuevos; segundo conflicto → ESTADO_INVALIDO | unit | `FirmarLoteUseCaseTest` |
| T5 · Simulador caído: la primera y las siguientes → SERVICIO_NO_DISPONIBLE sin más llamadas | unit | `FirmarLoteUseCaseTest` |
| T6 · Autorización: sin FIRMAR o DELEGADO → 403 (firma y bandeja) | unit + integ | `FirmarLoteUseCaseTest`, `FirmaIT` |
| T7 · Integración con PostgreSQL + WireMock (sim-firmas-poderes): persistencia de firma, estado, versión, grupo e historial (FIRMA y FIRMA_RECHAZADA); un rechazo no cambia `estado` ni `version` | integ | `FirmaIT` |
| T8 · Contrato con sim-firmas-poderes: request (cuenta, monto, rutFirmante, firmantesPrevios con los RUT previos), JWT y correlation-id; respuestas fuera de contrato → SERVICIO_NO_DISPONIBLE | integ | `PoderesRestAdapterIT` (WireMock) |
| T9 · Concurrencia: Carla y Diego a la vez → FIRMADA con 2 firmas; el mismo usuario dos veces a la vez → una FIRMA_DUPLICADA | integ | `FirmaConcurrenciaIT` |
| T10 · Bandeja: solo la empresa activa, REGISTRADA/FIRMA_PARCIAL, firmables ahora, sin las firmadas por el usuario | integ | `BandejaFirmaIT` |
| T11 · Lote: 0, 11 o repetidos → 400 LOTE_INVALIDO; otra empresa → OPERACION_NO_ENCONTRADA | integ | `FirmaIT` |
| T12 · Semilla: 4 operaciones con fecha = próximo día de lunes a viernes; la de $40M con la firma de Diego | integ | `SemillaOperacionesIT` |
| T13 · BFF: orden 403 → 400 → TOTP → servicio (sin consumir el TOTP si falla antes); 401 TOTP_INVALIDO sin llamar a ms-operaciones; 503; respuesta solo con campos del contrato; redacción de `codigoTotp` | unit (supertest) | `firmas.test.ts`, `usuariosClient.test.ts`, `operacionesClient.test.ts` |
| T14 · Frontend: tabla, selección hasta 10 y mensaje, diálogo de clave, 401 TOTP_INVALIDO mantiene el diálogo, resultado por operación, vacía; interceptor no cierra sesión con TOTP_INVALIDO; guard | unit | `bandeja-firma.spec.ts`, `interceptores.spec.ts`, `guards.spec.ts` |
| T15 · E2E: Ana registra $120M; Carla firma (FIRMA_PARCIAL) y Diego firma (FIRMADA, "Directorio"), con el código del token virtual | e2e | `e2e/firma.spec.ts` |
| T16 · Hora de Chile: 23:30 de Chile (= día siguiente en UTC) con fecha de hoy → CORTE_HORARIO; 00:00 con fecha de ayer → ESTADO_INVALIDO; 23:59 con fecha de mañana → firmable y en la bandeja; bandeja a las 15:59:59 / 16:00:00 | unit + integ | `OperacionFirmaTest`, `BandejaFirmaIT` |
| T17 · Precedencia y cero llamadas al simulador en los rechazos locales (estado > duplicada > fecha > corte) | unit | `FirmarLoteUseCaseTest` |
| T18 · Reintento: segunda llamada al simulador con el RUT del otro firmante en `firmantesPrevios`; sin firmas ni eventos huérfanos | unit + integ | `FirmarLoteUseCaseTest`, `FirmaConcurrenciaIT` |
| T19 · Concurrencia forzada con barrera: las dos evaluaciones leen `firmantesPrevios=[]`; resultado 1 PARCIAL + 1 COMPLETA, 2 eventos FIRMA, `version` +2. Mismo usuario dos veces → una FIRMA_DUPLICADA, nunca 500 | integ | `FirmaConcurrenciaIT` |
| T20 · Cortocircuito con validaciones locales: [timeout, inexistente, duplicada] → SERVICIO_NO_DISPONIBLE, OPERACION_NO_ENCONTRADA, FIRMA_DUPLICADA; simulador llamado 1 vez | unit | `FirmarLoteUseCaseTest` |
| T21 · Simulador lento (2,5 s) y fuera de contrato (COMPLETA sin grupo, sin `resultado`, 400, 500, no JSON) → SERVICIO_NO_DISPONIBLE; RUT enviado sin puntos y con `K` mayúscula | integ | `PoderesRestAdapterIT` |
| T22 · Multiempresa: APODERADO de Pacífico sobre una op de Los Robles y UUID aleatorio → la misma respuesta (`OPERACION_NO_ENCONTRADA`, `numero`/`estado` null); Elena en Pacífico (DELEGADO) → 403; apoderado sin FIRMAR y delegado con FIRMAR → 403 en las dos capas, sin validar el TOTP | integ + BFF | `FirmaIT`, `firmas.test.ts` |
| T23 · E6 con la semilla y E3 con `elenaEnLosRobles()`: E3 solo se prueba en el servicio, porque la empresa activa de Elena en el portal es Comercial Pacífico (HU-02 mínima). Bruno completa con "Gerencia General" la de $40M con Diego previo (RN-12) | integ | `FirmaIT` |
| T24 · Lote de 1 y de 10 OK; lote de 10 < 2 s con WireMock; un conflicto no afecta a las otras del lote (`REQUIRES_NEW`) | integ | `FirmaIT` |
| T25 · Semilla: contenido (firma de Diego PARCIAL sin grupo, historial con Ana y FIRMA de Diego, SIN_CARGO) y fecha = primer día hábil posterior a hoy en Chile; no carga sin local/demo | integ | `SemillaOperacionesIT` |
| T26 · BFF: errores combinados (11 IDs + TOTP "abc" → 400 LOTE_INVALIDO sin validar el TOTP); formatos de `codigoTotp` (número, "012345" conserva el cero, 5/7 dígitos, espacios); ms-usuarios falla al validar → 503 sin llamar a ms-operaciones; ms-operaciones falla tras el TOTP → 503 | BFF | `firmas.test.ts` |
| T27 · Frontend: Ana no ve "Firmar" en el menú; Confirmar deshabilitado (< 6 dígitos o en curso) y doble click → una sola petición; 10 OK, la 11.ª bloqueada, desmarcar y volver a marcar | unit | `layout.spec.ts`, `bandeja-firma.spec.ts` |

Los bordes del algoritmo de poderes (límites exactos, desempate, grupos no vigentes) ya están en `EvaluadorFirmaTest` de sim-firmas-poderes (HU-12b); aquí no se repiten. "OpenAPI publicada" se verifica con `OpenApiOperacionesIT`. La cobertura ≥ 85 % de `application` no tiene umbral automático (no hay JaCoCo en el build); se cubre con los tests unitarios de los casos de uso.

## Tickets
1. **TAV-BE-04a** · ms-operaciones: dominio de la firma y casos de uso, con tests unitarios.
2. **TAV-BE-04b** · ms-operaciones: V4, persistencia, `PoderesRestAdapter`, controller, config, semilla e IT. Compose: `SIM_FIRMAS_PODERES_URL`.
3. **TAV-BFF-04** · BFF: bandeja y firma, clientes y tests.
4. **TAV-FE-04** · frontend: bandeja, diálogos, interceptor, tests.
5. **TAV-QA-02** · E2E de la firma conjunta.
6. **TAV-DOC** · readme: F3 (regla de fecha), §2.2, §3 (estado de implementación), §4 (bandeja, firma y `CORTE_HORARIO` en la firma), backlog.

## Dudas y supuestos
**Decisiones de Marco (2026-12-14):**
1. **Fechas.** Una operación no puede quedar con fecha de curse pasada: lo controla el front y después el backend. La firma de una operación con fecha de hoy desde las 16:00 no tiene sentido, porque ya no se podrá liberar. → Ninguno de los dos casos aparece en la bandeja, y por API se rechazan (`ESTADO_INVALIDO` la vencida, `CORTE_HORARIO` la de hoy desde las 16:00).
2. **Las operaciones que el usuario ya firmó no aparecen en su bandeja.**
3. **Semilla de demo con fechas relativas** (4 operaciones con los montos del Gherkin).

**Decisiones de Marco (puerta 1, 2026-12-15):**
4. **Todos los rechazos van al historial** como `FIRMA_RECHAZADA` con el código en `detalle` (salvo `OPERACION_NO_ENCONTRADA`).
5. **Regla de fechas confirmada:** vencida → `ESTADO_INVALIDO` ("La fecha de curse ya pasó"); hoy desde las 16:00 → `CORTE_HORARIO`. Se agrega a F3.
6. **Mensajes por operación aprobados** (tabla del BFF).

**Supuestos técnicos:**
- El TOTP se valida en el BFF (readme §2.2); ms-operaciones no lo vuelve a validar, pero sí la funcionalidad y el tipo.
- Si ms-operaciones falla después de validar el TOTP, el código ya quedó consumido: el usuario debe esperar el siguiente (hasta 30 s).
- La fecha "próximo día de lunes a viernes" de la semilla no considera feriados (ms-operaciones no lee el schema de ms-feriados); la firma no exige día hábil.
- La bandeja no pagina: una empresa demo tiene pocas operaciones.
- La nota de HU-04 del readme ("indica si el usuario ya las firmó") se cambia por la decisión 2 en este PR.
- "Ya utilizado" en E8: el BFF recibe el mismo `valido: false` que con un código erróneo; el antirreplay se probó en HU-10.

**Decisiones técnicas de la implementación (TAV-BE-04b):**
7. **Transacciones.** En vez de `TransactionTemplate` con `REQUIRES_NEW`, cada método del puerto de persistencia es su propia transacción corta y el control de versión va en el `UPDATE ... WHERE version = ?`. La semántica es la misma: un conflicto o un fallo no arrastra al resto del lote, y un rechazo se registra en una transacción aparte.
8. **JDBC en el adaptador de la firma.** `FirmaRepositoryAdapter` usa `JdbcTemplate` (como `SemillaTotpRepositoryAdapter` de ms-usuarios) en lugar de una `FirmaJpaEntity`: el UPDATE condicional y la consulta de la bandeja (`NOT EXISTS` sobre `firma`) se expresan directamente. Los errores se registran solo con el SQLState, como en HU-03.
9. **Compose.** No se agrega `SIM_FIRMAS_PODERES_URL` al compose: el valor por defecto (`http://sim-firmas-poderes:8085`) ya es el del servicio, igual que con ms-feriados, ms-bancos y sim-core-cuentas.
10. **Semilla sin tabla temporal.** El usuario `operaciones` no puede crear tablas temporales (mínimo privilegio, db/init), así que la fecha de curse se calcula en un CTE del propio INSERT.
11. **`firma_grupo_ck`.** V4 agrega un CHECK que el readme §3.2 no nombra: `grupo_completado` solo en las firmas `COMPLETA` (el mismo invariante que el record `Firma`).
12. **Puerto aparte.** En vez de ampliar `OperacionRepositoryPort` (HU-03), la firma usa su propio puerto, `FirmaRepositoryPort` (`buscar`, `guardarFirma`, `registrarEvento`, `bandejaFirma`), implementado por `FirmaRepositoryAdapter` (JDBC). Así el adaptador JPA del registro no cambia. Las transacciones por método del adaptador están en el ADR-0005.
13. **Revisión adversarial.** Una falla de infraestructura (base o pool) en una operación solo rechaza esa operación con `SERVICIO_NO_DISPONIBLE` (RN-14). El lote tiene un presupuesto de 2 s (`tav.firma.presupuesto`), que se revisa antes de cada operación y de cada reintento; pasado ese plazo, las operaciones restantes se rechazan con `SERVICIO_NO_DISPONIBLE` sin tocar la base ni el simulador (y por eso sin evento en el historial), y el peor caso queda en 9 s, por debajo de los 10 s del BFF. Si falla el registro del rechazo en el historial, se responde igual con el código de negocio. Si la falla ocurre al guardar la firma, el resultado es incierto: no se registra `FIRMA_RECHAZADA` y se informa el estado releído. Si no se pudo leer la operación, `numero` y `estado` van en null. Ante `FIRMA_DUPLICADA` se informa el estado actual de la operación. La semilla V1000 convive con las migraciones futuras gracias a `out-of-order` (ADR-0004).
