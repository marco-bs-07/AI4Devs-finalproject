# HU-05 · Liberar operaciones (individual o lote)
Issue: #10 · Rama: `hu-05-liberacion` · Reglas: RN-07, RN-14, RN-16 a RN-19 · Depende de: HU-04 (firma), HU-12a (sim-core-cuentas). HU-09 (cargo programado) queda fuera por ADR-0001.

## Alcance
**Entra:**
- **ms-operaciones:**
  - `POST /operaciones/liberaciones`: liberación en lote (1 a 10). Cada operación se procesa por separado (RN-14):
    - fecha de hoy → cargo inmediato en el core, con reversa ante timeout;
    - fecha futura → LIBERADA con cargo `PENDIENTE`.
  - `GET /operaciones/bandeja-liberacion`: FIRMADAS liberables, saldos de las cuentas de la empresa y aviso de corte (decisiones 2 y 3).
  - Puerto `CargoPort` hacia sim-core-cuentas (`POST /cargos` con read timeout de 3 s y `POST /cargos/{id}/reversa`). `CuentasPort` pasa a devolver también el saldo.
  - Semilla `V1001__semilla_liberacion.sql`: 4 FIRMADAS de Los Robles, una en cada cuenta de escenario (decisión 4).
- **BFF:** `POST /api/v1/operaciones/liberaciones` y `GET /api/v1/operaciones/bandeja-liberacion`, con `autorizar('LIBERAR')`. Sin TOTP (RN-15). Timeout propio de 20 s para la liberación.
- **frontend:** bandeja `/liberacion` (reemplaza "en construcción"), encabezado de saldos, alerta de corte, diálogo de confirmación y diálogo de resultado por operación.
- **readme:** F4, §2.2 (contratos internos), §4 (bandeja, liberación y códigos), demo de liberación, estado de implementación y backlog.

**No entra:**
- **HU-09 (cargo programado a las 08:00):** recorte de ADR-0001. Una operación con fecha futura queda LIBERADA con cargo `PENDIENTE` y **nadie ejecuta ese cargo** mientras no exista HU-09. Se documenta en el readme.
- **Job de conciliación** (readme §5 HU-05, notas): no se construye. Si el proceso se interrumpe con `estado_cargo = EN_PROCESO`, o la reversa falla, la operación queda marcada para una conciliación futura (supuesto S3) y se documenta como pendiente.
- **Tabla `shedlock`:** solo la necesitan los jobs, y HU-05 no construye ninguno. Se agrega con la primera HU que tenga un job (HU-08).
- La consulta y el detalle con historial (HU-06), la anulación (HU-07) y la caducidad (HU-08).

## Criterios de aceptación
Los Gherkin del readme §5 (HU-05), en particular:
- E1 · Liberación del día dentro del horario → LIBERADA / APLICADO, con el cargo aplicado en la cuenta.
- E2 · Corte horario (16:00 con fecha de hoy) → `CORTE_HORARIO`; sigue FIRMADA.
- E3 · Fecha futura, a cualquier hora → LIBERADA / `PENDIENTE` (el cargo de las 08:00 queda fuera: HU-09).
- E4 · Saldo insuficiente (cuenta `0011223345`) → RECHAZADA / `SALDO_INSUFICIENTE`.
- E5 · Cuenta bloqueada (`0011223346`) → RECHAZADA / `CUENTA_BLOQUEADA`.
- E6 · Timeout del core (`0011223347`) → se instruye la reversa; RECHAZADA / `TIMEOUT_CORE` / cargo `REVERSADO`; sin reintento.
- E7 · Lote mixto (3344 + 3345) → LIBERADA y RECHAZADA - SALDO_INSUFICIENTE, con el resultado de cada una.
- E8 · Una operación en FIRMA_PARCIAL dentro del lote → `ESTADO_INVALIDO`, sin afectar al resto.

Escenarios **propuestos** (de las decisiones de Marco del 2026-12-15):
```gherkin
  Escenario: Fecha de curse vencida (decisión 3)
    Dado una operación FIRMADA con fecha de curse de ayer
    Cuando Ana intenta liberarla
    Entonces se rechaza con "ESTADO_INVALIDO" ("La fecha de curse ya pasó")
    Y no aparece en la bandeja de liberación

  Escenario: Bandeja después de las 16:00 (decisión 3)
    Dado son las 16:30
    Cuando Ana abre la bandeja de liberación
    Entonces ve la alerta de corte horario
    Y las operaciones con fecha de hoy aparecen pero no se pueden seleccionar
    Y las de fecha futura sí se pueden seleccionar

  Escenario: Lote que agota su tiempo (decisión 1)
    Dado un lote cuyas primeras operaciones consumieron el presupuesto de tiempo
    Entonces las operaciones restantes se informan con "SERVICIO_NO_DISPONIBLE"
    Y siguen FIRMADAS, sin que se envíe nada al core

  Escenario: Saldos en el encabezado (decisión 2)
    Cuando Ana abre la bandeja de liberación
    Entonces ve el saldo disponible de cada cuenta corriente de la empresa activa
    Y si el core no responde, la bandeja se muestra igual con el aviso "Saldos no disponibles"
```

## Diseño por capa

### ms-operaciones
- **Dominio:**
  - `Operacion.rechazoDeLiberacion(ahora)` → `Optional<RechazoLiberacion>`. Precedencia:
    1. estado ≠ FIRMADA, o `estadoCargo` ≠ SIN_CARGO (por ejemplo, otra liberación en curso) → `ESTADO_INVALIDO`;
    2. fecha de curse < hoy → `ESTADO_INVALIDO` ("La fecha de curse ya pasó");
    3. fecha de curse = hoy y hora ≥ 16:00 (America/Santiago) → `CORTE_HORARIO`.
  - Transiciones, cada una con su `EventoHistorial`:
    - `iniciarCargo(usuario, ahora)` → FIRMADA / `EN_PROCESO`, sin evento;
    - `liberarConCargoPendiente(usuario, ahora)` → LIBERADA / `PENDIENTE`, evento `LIBERACION` (detalle `CARGO_PENDIENTE`);
    - `aplicarCargo(ahora)` → LIBERADA / `APLICADO`, evento `LIBERACION`;
    - `rechazarPorCore(motivo, estadoCargo, ahora)` → RECHAZADA, `motivo_rechazo` y `estado_cargo` `RECHAZADO` o `REVERSADO`, evento `RECHAZO_CORE` (detalle = motivo).
    - Todas guardan `usuario_liberacion_id` y `liberada_en` (momento del intento).
  - `CodigoRechazoLiberacion`: `ESTADO_INVALIDO`, `CORTE_HORARIO`, `OPERACION_NO_ENCONTRADA`, `SERVICIO_NO_DISPONIBLE`, `SALDO_INSUFICIENTE`, `CUENTA_BLOQUEADA`, `TIMEOUT_CORE`, cada uno con su mensaje (ver Contratos).
- **Aplicación:**
  - `LiberarLoteUseCase`:
    - autorización: funcionalidad `LIBERAR` (delegado o apoderado); si no, 403 `SIN_FUNCIONALIDAD`;
    - lote de 1 a 10, sin repetidos ni nulos; si no, 400 `LOTE_INVALIDO`;
    - por cada ID, en orden:
      1. si se agotó el presupuesto (`tav.liberacion.presupuesto`, 8 s; se agota con > 8 s, como en la firma), `SERVICIO_NO_DISPONIBLE` sin tocar la base ni el core (decisión 1). El presupuesto se mide con una **fuente de tiempo aparte** (`InstantSource` inyectado, el del sistema en producción y en los IT), no con el `Clock` de negocio: en los IT el reloj de negocio está fijo y el presupuesto nunca se agotaría. Solo se revisa antes de leer cada operación; una vez en `EN_PROCESO`, la operación se termina;
      2. leer por `id` y `empresaId`; si no existe, `OPERACION_NO_ENCONTRADA`;
      3. validar con `rechazoDeLiberacion`; un rechazo local no cambia la operación ni deja evento (decisión 7);
      4. fecha futura → guardar LIBERADA / `PENDIENTE` (una transacción, con control de versión);
      5. fecha de hoy → guardar `EN_PROCESO` con control de versión (transacción 1). Si hay conflicto, releer y validar de nuevo una vez; si ya no es liberable, el rechazo correspondiente (normalmente `ESTADO_INVALIDO`). Así dos liberaciones concurrentes no generan dos cargos, aunque el cargo además es idempotente en el core;
      6. `CargoPort.cargar(id, cuenta, monto)`:
         - `OK` → LIBERADA / `APLICADO`;
         - `SALDO_INSUFICIENTE` o `CUENTA_BLOQUEADA` → RECHAZADA / `RECHAZADO`;
         - **resultado incierto** (timeout de lectura, conexión cortada después de enviar, 5xx, 200 fuera de contrato) → `CargoPort.reversar(id)`. Con `REVERSADA` o `NO_APLICA` queda RECHAZADA / `TIMEOUT_CORE` / **`REVERSADO`** en ambos casos (RN-19, sin reintento; decisión 6). Si la reversa también falla, queda **RECHAZADA / `TIMEOUT_CORE` con el cargo `EN_PROCESO`**: el cargo es indeterminado y lo resolverá una conciliación futura (decisión 5, S3);
         - **409 `CARGO_REVERSADO`** (determinista: ya se reversó) → RECHAZADA / `TIMEOUT_CORE` / `REVERSADO`, sin llamar a la reversa;
         - **404 `CUENTA_NO_ENCONTRADA`** o **409 `CARGO_INCONSISTENTE`** (deterministas, no deberían ocurrir: la cuenta y el monto vienen de la operación registrada) → **sin reversa**, porque reversar ante `CARGO_INCONSISTENTE` podría anular un cargo legítimo. Para el 404 se vuelve a SIN_CARGO, la operación sigue FIRMADA y se responde `SERVICIO_NO_DISPONIBLE`. El 409 inconsistente deja la operación en FIRMADA / `EN_PROCESO` (S3). Ambos se registran con `LOG.error`;
         - **la petición no salió** (conexión rechazada, timeout de conexión o host que no resuelve: `ConnectException`, `SocketTimeoutException` de conexión o `UnknownHostException`) → se vuelve a SIN_CARGO, la operación sigue FIRMADA y se responde `SERVICIO_NO_DISPONIBLE`. El resto del lote ya no llama al core: cortocircuito como en la firma. Las de fecha futura sí se liberan, porque no lo necesitan. Si falla la base al volver a SIN_CARGO, queda `EN_PROCESO` (S3);
      7. guardar el resultado (transacción 2). Si la base falla después del cargo, o hay un conflicto de versión en la transacción 2 (no debería pasar, porque `EN_PROCESO` bloquea a los demás), la respuesta es `SERVICIO_NO_DISPONIBLE` y la operación queda `EN_PROCESO` (supuesto S3), con `LOG.error`.
    - Una falla de infraestructura solo afecta a su operación (RN-14, igual que HU-04).
  - `BandejaLiberacionUseCase`: misma autorización.
    - Operaciones FIRMADAS de la empresa, con cargo SIN_CARGO y fecha ≥ hoy, ordenadas por fecha de curse y número. Cada una lleva `liberableAhora` (false si es de hoy y son las 16:00 o más).
    - `corteHorario` (true desde las 16:00).
    - `saldos[]` de **todas** las cuentas de la empresa activa, con `{cuenta, saldo, bloqueada}`, desde `CuentasPort` (decisión 2). Si el core falla, `saldos: null` y la bandeja responde igual.
- **Puertos y adaptadores:**
  - `CargoPort` + `CargoRestAdapter` sobre un `LlamadaRemota` de sim-core-cuentas con connect 1 s y **read 3 s**. Los 3 s están en el diagrama de secuencia y en la fila del core en §2.2; la fila de ms-operaciones dice 2 s, y se aclara en el readme. `LlamadaRemota` agrega `PeticionNoEnviadaException`, subclase de `ServicioNoDisponibleException`, para los casos en que la petición no salió. Los demás clientes no cambian. El cargo devuelve un resultado cerrado: `Ok`, `SaldoInsuficiente`, `CuentaBloqueada`, `Incierto`, `YaReversado`, `NoAplicable` (404 o 409 inconsistente) y `NoEnviado`. Propaga el JWT interno del usuario y el correlation-id. Los logs enmascaran la cuenta.
  - `CuentasPort` agrega `saldosDe(rut)` → `[{numero, saldo, bloqueada}]`. `cuentasDe` sigue igual para el registro.
  - `LiberacionRepositoryPort` + `LiberacionRepositoryAdapter` (JDBC, mismo patrón que la firma: ADR-0005): `buscar`, `guardar(operacion, evento?, versionLeida)` con `UPDATE ... WHERE version = ?` y `bandeja(empresaId, desde)`.
- **Migraciones:**
  - sin cambios de esquema: las columnas `estado_cargo`, `motivo_rechazo`, `usuario_liberacion_id` y `liberada_en` existen desde V2;
  - `db/seed/V1001__semilla_liberacion.sql` (solo local/demo; ADR-0004): 4 FIRMADAS de Los Robles registradas por Ana y firmadas por Bruno ("Gerencia General"):

    | Cuenta | Monto | Resultado esperado |
    |---|---|---|
    | 3344 | $30.000.000 | OK |
    | 3345 | $10.000.000 | saldo insuficiente |
    | 3346 | $20.000.000 | bloqueada |
    | 3347 | $25.000.000 | timeout |

    Fecha de curse = **hoy si es hábil y, si no, el próximo día hábil**, calculada al aplicar la semilla. Feriados copiados como en V1000. Historial: REGISTRO + FIRMA.

### bff
- `POST /api/v1/operaciones/liberaciones`. Orden: sesión (401) → `autorizar('LIBERAR')` (403) → lote, 1 a 10 UUID sin repetidos (400 `LOTE_INVALIDO`) → ms-operaciones con un timeout de **20 s** (`TIMEOUT_LIBERACION_MS`; ver la decisión técnica T1). Respuesta solo con los campos del contrato. Si ms-operaciones falla → 503.
- `GET /api/v1/operaciones/bandeja-liberacion` con `autorizar('LIBERAR')`.

### frontend
- Ruta `/liberacion` con un guard por funcionalidad `LIBERAR`. El menú ya existe.
- **Encabezado "Saldos disponibles":** una línea por cuenta, con la cuenta enmascarada (`****3344`), el saldo con separador de miles y la etiqueta "Bloqueada" si corresponde. Si `saldos` es null, "Saldos no disponibles"; si es `[]`, "La empresa no tiene cuentas corrientes".
- Alerta de corte cuando `corteHorario`: "Después de las 16:00 solo se pueden liberar operaciones con fecha de curse futura".
- Tabla con selección (máximo 10, con mensaje al intentar la 11.ª). Las filas con `liberableAhora = false` quedan deshabilitadas. Columnas: N°, cuenta cargo enmascarada, beneficiario, banco, monto, fecha de curse.
- "Liberar seleccionadas" abre el diálogo de confirmación ("Va a liberar N operaciones por un total de $X", con Cancelar y Liberar) y después el diálogo "Resultado de la liberación", con una línea por operación:
  - "Liberada (cargo aplicado)";
  - "Liberada (cargo programado para el dd/mm)";
  - "Rechazada: <mensaje>".
  Al aceptar se recarga la bandeja.
- Mientras la petición está en curso, el botón queda deshabilitado (sin doble envío).

## Contratos
| Endpoint | Request | Response | Errores |
|---|---|---|---|
| `POST /operaciones/liberaciones` (ms y BFF) | `{operacionIds: [uuid] (1..10, sin repetidos)}` | `200 {resumen: {total, exitosas, rechazadas}, resultados: [{operacionId, numero, resultado: LIBERADA\|RECHAZADA, estado, estadoCargo, fechaCurse, codigoError, mensaje}]}`, en el orden del request. `numero`, `estado`, `estadoCargo` y `fechaCurse` van en null si la operación no existe o no se leyó; `codigoError` y `mensaje` en null en las exitosas. `estadoCargo` admite todos los valores de §3.2 (`SIN_CARGO` en un rechazo local; `EN_PROCESO` si el cargo quedó indeterminado). `fechaCurse` sirve para el texto "cargo programado para el dd/mm". §4 se actualiza (enum completo y nullable) | 400 `LOTE_INVALIDO` · 401 · 403 `SIN_FUNCIONALIDAD` / `ACCESO_DENEGADO` · 503 (solo BFF) |
| `GET /operaciones/bandeja-liberacion` (ms y BFF) | — | `200 {corteHorario, saldos: [{cuenta, saldo, bloqueada}] \| null, operaciones: [{id, numero, cuentaCargo, nombreBeneficiario, bancoAbonoNombre, monto, fechaCurse, liberableAhora}]}` | 401 · 403 |
| `POST /cargos` (core, existente) | `{idOperacion, cuenta, monto}` (monto como entero JSON) | `200 {idOperacion, resultado: OK\|SALDO_INSUFICIENTE\|CUENTA_BLOQUEADA, saldoResultante}` | 404 / 409 → deterministas (ver arriba); 5xx, timeout de lectura o conexión cortada → incierto. Con el escenario forzado (3347), el core duerme 5 s **fuera de la transacción** y el cliente corta a los 3 s: la reversa llega antes y responde `NO_APLICA`, y deja la marca que rechaza el cargo cuando este despierta. **Contra el simulador real, E6 siempre es `NO_APLICA`.** |
| `POST /cargos/{id}/reversa` (core, existente) | — | `200 {resultado: REVERSADA\|NO_APLICA}` | otro → la reversa falló |

Mensajes por operación:

| Código | Mensaje |
|---|---|
| `ESTADO_INVALIDO` | "La operación no está firmada o ya fue procesada" (vencida: "La fecha de curse ya pasó") |
| `CORTE_HORARIO` | "Después de las 16:00 no se liberan operaciones con fecha de curse de hoy" |
| `OPERACION_NO_ENCONTRADA` | "Operación no encontrada" |
| `SALDO_INSUFICIENTE` | "Saldo insuficiente en la cuenta cargo" |
| `CUENTA_BLOQUEADA` | "La cuenta cargo está bloqueada" |
| `TIMEOUT_CORE` | "El core no confirmó el cargo; se instruyó su reversa" (cubre el timeout y las otras respuestas inciertas) |
| `SERVICIO_NO_DISPONIBLE` | "No se pudo procesar la liberación; intente nuevamente" |

**Cargo indeterminado** (decisión de Marco en la revisión del PR, 2026-12-15): si el resultado es `SERVICIO_NO_DISPONIBLE` o `TIMEOUT_CORE` y la operación quedó con el cargo `EN_PROCESO` (la reversa falló, 409 `CARGO_INCONSISTENTE` o la base cayó después del cargo), el código se mantiene y el mensaje es "Resultado del cargo en verificación, no reintente". El cargo pudo aplicarse y la operación sale de la bandeja hasta la conciliación.

## Plan de tests
| Criterio / regla | Nivel | Test |
|---|---|---|
| T1 · `rechazoDeLiberacion`: estados, cargo ≠ SIN_CARGO, vencida, hoy a las 15:59:59 / 16:00:00, futura a las 22:00 (E2, E3); hora de Chile con un instante UTC del día siguiente | unit | `OperacionLiberacionTest` |
| T2 · Transiciones: EN_PROCESO, LIBERADA/PENDIENTE, LIBERADA/APLICADO, RECHAZADA con RECHAZADO/REVERSADO, eventos y usuario de liberación | unit | `OperacionLiberacionTest` |
| T3 · `LiberarLoteUseCase` con puertos en memoria: E1–E8, no encontrada, orden y resumen | unit | `LiberarLoteUseCaseTest` |
| T4 · Incierto → reversa (REVERSADA y NO_APLICA) → TIMEOUT_CORE/REVERSADO; reversa falla → TIMEOUT_CORE/EN_PROCESO; **una sola llamada a `cargar`** (sin reintento, RN-19) | unit | `LiberarLoteUseCaseTest` |
| T5 · Conexión rechazada → SERVICIO_NO_DISPONIBLE, vuelve a SIN_CARGO, sigue FIRMADA y cortocircuito del resto del lote | unit | `LiberarLoteUseCaseTest` |
| T6 · Presupuesto: latencia simulada en el core falso; índice exacto en que empieza SERVICIO_NO_DISPONIBLE, sin lecturas ni cargos posteriores | unit | `LiberarLoteUseCaseTest` |
| T7 · Conflicto de versión al pasar a EN_PROCESO → relectura → ESTADO_INVALIDO, sin llamar al core; falla de la base en una operación no afecta al resto | unit | `LiberarLoteUseCaseTest` |
| T8 · Autorización: sin LIBERAR → 403 en las dos capas; delegado y apoderado con LIBERAR pueden | unit + integ + BFF | `LiberarLoteUseCaseTest`, `LiberacionIT`, `liberaciones.test.ts` |
| T9 · PostgreSQL + WireMock (core): los 4 resultados del core (OK, saldo, bloqueo, timeout + reversa) con estado, estado de cargo, motivo, usuario, `liberada_en`, versión e historial (LIBERACION / RECHAZO_CORE) | integ | `LiberacionIT` |
| T10 · Contrato con el core: cuerpo de `POST /cargos`, JWT, correlation-id, read timeout de 3 s (stub lento de 3,5 s → incierto), respuestas fuera de contrato, `ConnectException` | integ | `CargoRestAdapterIT` (WireMock) |
| T11 · Concurrencia: dos liberaciones simultáneas de la misma operación → una LIBERADA y una ESTADO_INVALIDO, **un solo `POST /cargos`** | integ | `LiberacionConcurrenciaIT` |
| T12 · Bandeja: empresa activa, solo FIRMADA con SIN_CARGO, vencidas ocultas, `liberableAhora` y `corteHorario` a las 15:59:59 / 16:00:00, saldos de todas las cuentas, `saldos: null` si el core falla | integ | `BandejaLiberacionIT` |
| T13 · Semilla V1001 con un prefijo de IDs propio (`0e000000-`) para no romper `SemillaOperacionesIT`: 4 FIRMADAS con firma COMPLETA de Bruno, montos por cuenta, versión, historial y fecha (hoy si es hábil, con el 31-12 como no hábil); no se carga sin local/demo; se aplica sobre un volumen que ya tiene V1000 (`out-of-order`) | integ | `SemillaLiberacionIT` (nueva) |
| T14 · Lote inválido (0, 11, repetidos, mal formado) → 400; otra empresa → OPERACION_NO_ENCONTRADA | integ | `LiberacionIT` |
| T15 · BFF: 401, 403 antes de validar el lote, 400 `LOTE_INVALIDO`, 503, campos del contrato, timeout de 20 s, bandeja | BFF | `liberaciones.test.ts`, `operacionesClient.test.ts` |
| T16 · Frontend: saldos y su ausencia, alerta de corte, filas deshabilitadas, selección hasta 10, confirmación con total, resultado por operación (aplicado, programado, rechazado), recarga, sin doble envío, guard y menú | unit | `bandeja-liberacion.spec.ts`, `guards.spec.ts` |
| T17 · E2E: Ana registra $120M en 3344 → Carla y Diego firman → Ana libera → LIBERADA. Si la fecha es hoy: cargo aplicado y saldo de 3344 descontado en el encabezado. Si es después de las 16:00 o un día no hábil: cargo programado | e2e | `e2e/liberacion.spec.ts` |

**Casos adicionales del `analista-qa`** (se incorporan a las clases de la tabla):
- `OperacionLiberacionTest`:
  - D1–D4: mismo instante UTC en verano e invierno de Chile, 23:30 de Chile = día siguiente en UTC, 00:00, y los bordes de 15:59:59.999999 y 16:00;
  - D5: precedencia del estado sobre la fecha;
  - D6: cargo ≠ SIN_CARGO, parametrizado;
  - D7: versión +1, grupo conservado y evento `RECHAZO_CORE` completo;
  - D8: el motivo y el estado de cargo inválidos no se aceptan (protege los CHECK).
- `LiberarLoteUseCaseTest`:
  - A1–A3: cuántas veces se llama a `cargar` y a `reversar` en cada resultado;
  - A4: orden y resumen;
  - A5: falla al volver a SIN_CARGO;
  - A6: cortocircuito con operaciones de hoy, futuras y vencidas mezcladas;
  - A7–A8: bordes del presupuesto;
  - A9: conflicto en la transacción 2;
  - A10: 200 fuera de contrato;
  - A11: 409 `CARGO_REVERSADO`;
  - A12: otra empresa, sin cargo;
  - A13: lote inválido antes de leer;
  - A14: Carla libera una operación que ella firmó.
- `CargoRestAdapterIT`:
  - C1–C3: puerto cerrado, timeout de conexión y host inexistente → no enviado;
  - C4: conexión cortada después de enviar → incierto;
  - C5: demora de 2,9 s → OK; de 3,1 s → incierto;
  - C6: resultados de la reversa;
  - C7: la reversa propaga el JWT y el correlation-id;
  - C8: el cuerpo, con el monto entero y la cuenta con ceros;
  - C9: logs con la cuenta enmascarada.
- `LiberacionIT`:
  - L1: E1–E8, con E6 = `NO_APLICA`;
  - L2: la reversa falla;
  - L3: un rechazo local no cambia versión, `actualizado_en` ni historial, y no llama a `/cargos`;
  - L4: una futura no llama al core;
  - L5: 404 y 409;
  - L6: 10 operaciones de hoy con demora real de 3,5 s → respuesta en < 18 s y solo unas pocas llamadas a `/cargos`;
  - L7: lote sano < 1 s;
  - L8: el mismo UUID en mayúsculas y minúsculas → 400;
  - L9–L10: token de servicio → 403; sin JWT → 401;
  - L11: sin LIBERAR → 403, sin escrituras ni llamadas al core;
  - L12: los IDs del body se ignoran.
- `BandejaLiberacionIT`:
  - B1: lo que no aparece;
  - B2: orden;
  - B3–B5: core con `[]`, caído o lento;
  - B6: `rutTitular` normalizado;
  - B7: se incluyen 3346 y 3347;
  - B8–B9: corte y vencidas.
- `LiberacionConcurrenciaIT`:
  - K1: [A,B] y [B,A] en paralelo → cada operación se libera una sola vez, con 2 cargos;
  - K2: firma tardía de una operación FIRMADA mientras se libera.
- BFF:
  - F1–F2: 401, y 403 sin llamar al servicio;
  - F3: **sin `soloApoderado`**: Ana (delegada) y Carla pueden;
  - F4: lote inválido;
  - F5: un `codigoTotp` en el body se ignora;
  - F6–F7: reenvío de 400/403 y 503;
  - F8: `TIMEOUT_LIBERACION_MS` solo en la liberación (y en `.env.example` y compose, vacío o con valor por defecto);
  - F9: solo campos del contrato;
  - F10: correlation-id.
- Frontend:
  - U1: seleccionar todo respeta las filas deshabilitadas y el tope de 10;
  - U2: fecha del cargo programado;
  - U3: un 503 muestra el mensaje y recarga la bandeja;
  - U4: corte entre la carga y la liberación;
  - U5: total con `BigInt` (10 × 999.999.999.999.999 supera `MAX_SAFE_INTEGER`);
  - U6: cuentas enmascaradas en el DOM;
  - U7: `saldos: []`;
  - U8: guard y menú;
  - U9: un solo POST con doble clic.
- E2E:
  - la aserción del saldo es la **diferencia** (−$120M), no el valor absoluto;
  - la operación se selecciona por su número;
  - el test tiene dos ramas según la hora (decisión técnica T4).

## Tickets
1. TAV-BE-05a · Dominio: `rechazoDeLiberacion`, transiciones, `CodigoRechazoLiberacion` y `LiberarLoteUseCase` / `BandejaLiberacionUseCase` con puertos en memoria (T1–T7).
2. TAV-BE-05b · Adaptadores: `CargoRestAdapter`, `saldosDe` en `CuentasPort`, `LiberacionRepositoryAdapter`, controller, config (`presupuesto`, read timeout de 3 s) y semilla V1001 (T8–T14).
3. TAV-BFF-05 · Rutas, cliente y timeout de 20 s (T15).
4. TAV-FE-05 · Bandeja de liberación con saldos, confirmación y resultado (T16).
5. TAV-QA-03 · E2E del flujo completo (T17).
6. Readme: F4, §2.2, §4, demo, estado y backlog. HU-09 y la conciliación quedan como pendientes documentados.

## Decisiones de Marco (2026-12-15)
1. **Lote que agota su tiempo:** las operaciones restantes no se intentan. Responden `SERVICIO_NO_DISPONIBLE`, siguen FIRMADAS y no se envía nada al core.
2. **Saldos:** al inicio del panel, como título, se muestran los saldos de **todas las cuentas de la empresa activa**, con la etiqueta "Bloqueada" en las bloqueadas.
3. **Fechas, igual que en la firma:** las vencidas se ocultan (por API, `ESTADO_INVALIDO`). Desde las 16:00, las de hoy se muestran deshabilitadas, con la alerta de corte (por API, `CORTE_HORARIO`).
4. **Semilla:** 4 FIRMADAS con fecha del arranque (hoy si es hábil o el próximo día hábil), una por cuenta de escenario.
5. **Reversa fallida:** RECHAZADA / `TIMEOUT_CORE` con el cargo `EN_PROCESO` (indeterminado, para una conciliación futura).
6. **Timeout sin cargo:** el estado de cargo es `REVERSADO` siempre tras un timeout, tanto con `REVERSADA` como con `NO_APLICA`, como dice el Gherkin.
7. **Historial:** los rechazos que no cambian la operación (`CORTE_HORARIO`, `ESTADO_INVALIDO`, `OPERACION_NO_ENCONTRADA`, `SERVICIO_NO_DISPONIBLE`) no dejan evento. Los del core quedan como `RECHAZO_CORE`.

## Decisiones técnicas
- **T1 · Tiempos.**
  - Peor caso de una operación en curso: lectura 2 s + EN_PROCESO + cargo 4 s (connect 1 s + read 3 s) + reversa 4 s (connect 1 s + read 3 s) + guardado ≈ 10–11 s. Corrección de la revisión adversarial: con la base saturada a la vez (espera de conexión de Hikari de 2 s por transacción) el peor caso puede llegar a ≈ 25 s; el BFF respondería 503 a los 20 s, el frontend recarga la bandeja y lo procesado queda guardado. Se acepta como riesgo.
  - Con un presupuesto de 8 s, el lote termina en ≈ 18 s como máximo. Por eso el BFF usa 20 s **solo para la liberación**; el resto de las rutas sigue con 10 s.
  - Un lote sano de 10 tarda < 1 s.
- **T2 · JDBC y transacción por método** en el adaptador de la liberación, igual que en la firma (ADR-0005). No hace falta un ADR nuevo.
- **T3 · Resultado incierto ⇒ reversa.** Solo los resultados **inciertos** (no se sabe si el core aplicó el cargo) se tratan como el timeout de RN-19: se instruye la reversa y la operación queda `TIMEOUT_CORE`. Los resultados deterministas (404, 409, la petición no enviada) no llevan reversa. Si la reversa confirma `REVERSADA` o `NO_APLICA`, el dinero no queda cargado. Si la reversa falla, el cargo queda indeterminado (decisión 5, S3).
- **T4 · E2E dependiente de la hora.** No se inyecta un reloj en el stack, porque sería un cambio de producción. El E2E tiene dos ramas: en un día hábil antes de las 16:00 verifica cargo aplicado y saldo −$120M; en otro momento, cargo programado. El PR deja constancia de la rama que se ejecutó. Cada corrida descuenta $120M de la 3344 ($2.000M): el readme documenta `docker compose down -v` para restaurar los saldos.
- **T5 · Readme en este PR:**
  - §2.2: read 3 s para el core;
  - §4: `estadoCargo` con el enum completo y nullable, `fechaCurse` en el resultado y la descripción del 400 con los repetidos;
  - Gherkin E3: marcar "el cargo a las 08:00" como HU-09 (ADR-0001);
  - umbral del corte "desde las 16:00" (≥), unificado en §1.3 y en las notas;
  - `shedlock` llega con la primera HU que tenga jobs (corrige "con HU-05").
- **T6 · Para HU-07** (anotado en el backlog): la anulación debe rechazar las FIRMADA con cargo `EN_PROCESO`.

## Dudas y supuestos
- **S1 · Rechazos locales sin evento:** confirmado por Marco (decisión 7).
- **S5 · `usuario_liberacion_id` y `liberada_en`** se guardan en todo intento que llega al core o que libera con cargo pendiente: LIBERADA y RECHAZADA por el core. Para una RECHAZADA, `liberada_en` es el momento del intento.
- **S6 · Demo:** la semilla V1001 solo muestra los 4 resultados del core si se aplicó un día hábil y la demo es ese mismo día antes de las 16:00. Si se aplicó un fin de semana, quedan LIBERADA/`PENDIENTE` al liberarlas; si se aplicó después de las 16:00, quedan en corte. El readme indica hacer `docker compose down -v` el día de la demo (decisión 4). Con un volumen que ya tiene V1000, V1001 se aplica en el siguiente arranque con la fecha de ese día.
- **S7 · Fecha futura sin HU-09:** el resultado dice "Liberada (cargo programado para el dd/mm)". El readme aclara que en esta entrega el cargo programado no se ejecuta (ADR-0001).
- **S2 · Quién libera:** cualquier usuario con `LIBERAR` en la empresa activa, también el que registró la operación. Sin segregación de funciones adicional (no la pide el readme).
- **S3 · Cargo indeterminado:** si la reversa falla o la base cae después del cargo, la operación queda con `estado_cargo = EN_PROCESO`. No vuelve a la bandeja (porque no está en SIN_CARGO) y la resolvería el job de conciliación, que no se construye. Se documenta como riesgo conocido en el readme.
- **S4 · Saldo informativo:** el saldo del encabezado es el del momento de abrir la bandeja. El core decide al cargar; no se valida el saldo antes de llamarlo.
