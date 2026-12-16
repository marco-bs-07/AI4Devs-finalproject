# HU-07 · Anular operación
Issue: #12 · Rama: hu-07-anular-operacion · Reglas: RN-07, RN-20 · Depende de: HU-06 (detalle), HU-05 (estado del cargo)

## Alcance
**Entra**
- `POST /operaciones/{id}/anulacion` en ms-operaciones y `POST /api/v1/operaciones/{id}/anulacion` en el BFF, con `ANULAR`. No llevan body.
- Se puede anular una operación en REGISTRADA, FIRMA_PARCIAL o FIRMADA (RN-20), con el cargo `SIN_CARGO` y la fecha de curse desde hoy (D3). Pasa a **ANULADA** y deja el evento `ANULACION` en el historial, con quién la anuló.
- Una FIRMADA con cargo `EN_PROCESO` **no** se anula (nota de HU-05): hay una liberación en curso o un cargo indeterminado, y el dinero puede estar cargado.
- No hay corte horario: se anula a cualquier hora, también con fecha de hoy desde las 16:00.
- Botón "Anular operación" en el detalle de la consulta (HU-06), con diálogo de confirmación. Solo aparece si el usuario tiene `ANULAR` y la operación es anulable.
- Una ANULADA sale de las bandejas de firma y de liberación, que solo muestran sus propios estados.

**No entra**
- Anulación en lote o desde las bandejas.
- Anular una LIBERADA, ni siquiera con el cargo `PENDIENTE` (RN-20 literal, decisión D5).
- Motivo de anulación (D2) y un bloque "Anulada por" en el detalle (D6): la anulación se ve en el historial.
- Notificaciones.

## Criterios de aceptación (propuestos)
```gherkin
Característica: Anular operación (HU-07)

  Antecedentes:
    Dado que Ana Delegada tiene ANULAR y CONSULTAR en Inversiones Los Robles

  Escenario: E1 · Anular una REGISTRADA
    Dado una operación REGISTRADA de Los Robles con fecha de curse futura
    Cuando Ana la anula
    Entonces la operación queda ANULADA con el cargo SIN_CARGO
    Y el historial incluye el evento ANULACION (REGISTRADA → ANULADA) de Ana, sin detalle
    Y la operación ya no aparece en la bandeja de firma

  Escenario: E2a · Anular una FIRMA_PARCIAL
    Dado una operación en FIRMA_PARCIAL con la firma de Diego
    Cuando Ana la anula
    Entonces queda ANULADA, la firma de Diego se conserva y el detalle la muestra
    Y ya no aparece en la bandeja de firma

  Escenario: E2b · Anular una FIRMADA sin cargo
    Dado una operación FIRMADA con cargo SIN_CARGO y el grupo Directorio
    Cuando Ana la anula
    Entonces queda ANULADA, conserva el grupo que completó la firma
    Y ya no aparece en la bandeja de liberación

  Escenario: E3 · Estado que no admite anulación
    Dado una operación LIBERADA (cargo APLICADO o PENDIENTE), RECHAZADA, ANULADA o CADUCADA
    Cuando se pide su anulación
    Entonces se responde 409 ESTADO_INVALIDO con "La operación está <estado> y no se puede anular"
    Y la operación no cambia (versión, actualizado_en e historial intactos)

  Escenario: E4 · Cargo en curso
    Dado una operación FIRMADA con cargo EN_PROCESO
    Cuando se pide su anulación
    Entonces se responde 409 ESTADO_INVALIDO con "La operación tiene un cargo en curso" y no cambia

  Escenario: E5 · Fecha de curse vencida (D3)
    Dado una operación REGISTRADA con fecha de curse anterior a hoy en Chile
    Cuando se pide su anulación
    Entonces se responde 409 ESTADO_INVALIDO con "La fecha de curse ya pasó" y no cambia
    Y el detalle no muestra el botón "Anular operación"

  Escenario: E6 · Sin corte horario
    Dado una operación REGISTRADA con fecha de curse hoy
    Cuando Ana la anula a las 16:00 o a las 23:59
    Entonces queda ANULADA

  Escenario: E7 · Sin la funcionalidad
    Dado que Carla no tiene ANULAR
    Cuando abre el detalle de una REGISTRADA, no ve el botón "Anular operación"
    Y si llama a la API, el BFF responde 403 SIN_FUNCIONALIDAD sin llamar al servicio
    Y el servicio también responde 403 SIN_FUNCIONALIDAD (403 ACCESO_DENEGADO sin empresa activa, 401 sin JWT interno)

  Escenario: E8 · Operación de otra empresa o inexistente
    Cuando se pide anular una operación de otra empresa, inexistente o con un id que no es UUID
    Entonces se responde 404 OPERACION_NO_ENCONTRADA

  Escenario: E9 · Concurrencia
    Dado que una firma o una liberación cambió la operación entre la lectura y el guardado de la anulación
    Entonces la anulación vuelve a leer una vez y decide con el estado nuevo:
      sigue anulable (por ejemplo, pasó a FIRMA_PARCIAL) → ANULADA; ya no lo es → 409 ESTADO_INVALIDO
    Y si la anulación ganó, la firma o la liberación posterior responde ESTADO_INVALIDO sin llamar al core
    Y si hay una liberación en curso (cargo EN_PROCESO), la anulación responde ESTADO_INVALIDO y la liberación termina normalmente

  Escenario: E10 · UI
    Dado que Ana está en el detalle de una REGISTRADA
    Cuando pulsa "Anular operación" y cancela el diálogo (botón, Esc o fuera del diálogo), la operación no cambia
    Cuando confirma, ve "Operación N° X anulada", el detalle se recarga con el estado Anulada y el botón desaparece
    Y si la API responde ESTADO_INVALIDO, ve el mensaje y el detalle se recarga
```

## Diseño por capa
### ms-operaciones
- **Dominio `Operacion`:**
  - `rechazoDeAnulacion(ahora)` devuelve `Optional<String>`. Evalúa en este orden y devuelve el primer motivo que encuentra:
    1. Estado distinto de REGISTRADA, FIRMA_PARCIAL y FIRMADA: "La operación está {Estado legible} y no se puede anular". Ejemplos: "Liberada", "Rechazada", "Anulada", "Caducada".
    2. Cargo distinto de `SIN_CARGO`: "La operación tiene un cargo en curso".
    3. Fecha de curse anterior a hoy en Chile: "La fecha de curse ya pasó" (`RechazoFirma.FECHA_VENCIDA`).
  - `anular(usuarioId, ahora)` devuelve `Anulacion(operacion, evento)`:
    - estado ANULADA, version + 1 y `actualizadoEn` = ahora;
    - conserva el cargo, el grupo y los datos de liberación;
    - el evento es `ANULACION` (estado anterior → ANULADA, usuario, `detalle` null);
    - si `rechazoDeAnulacion` no está vacío, lanza `IllegalStateException`.
  - Nueva excepción `EstadoInvalidoException extends ErrorNegocioException` (código `ESTADO_INVALIDO`).
- **Aplicación:**
  - `AnularOperacionUseCase.anular(SolicitanteAnulacion, operacionId)`. `SolicitanteAnulacion` lleva el usuario, la empresa y las funcionalidades; FUNCIONALIDAD = "ANULAR".
  - Pasos:
    1. Exige `ANULAR` (`SinFuncionalidadException`) antes de leer.
    2. `buscar(id, empresaId)`; si no la encuentra, `OperacionNoEncontradaException`.
    3. `rechazoDeAnulacion(reloj.instant())`; si hay rechazo, `EstadoInvalidoException(mensaje)`.
    4. `guardar(anulacion, versionLeida)`.
    5. Ante un `ConflictoDeVersionException`, **un reintento** con relectura (el mismo patrón de la firma y la liberación). Un segundo conflicto da `EstadoInvalidoException("La operación cambió; actualice el detalle")`.
  - Devuelve la operación anulada.
  - Puerto `AnulacionRepositoryPort`: `buscar` y `guardar`. Cada método es una transacción propia (ADR-0005). Reutiliza `ConflictoDeVersionException`.
- **Infraestructura:**
  - `AnulacionRepositoryAdapter` (JDBC, con `statement_timeout`):
    - `UPDATE operacion SET estado='ANULADA', actualizado_en=?, version=? WHERE id=? AND version=? AND estado IN ('REGISTRADA','FIRMA_PARCIAL','FIRMADA') AND estado_cargo='SIN_CARGO'`. La condición de estado es defensa en profundidad; 0 filas → conflicto.
    - Inserta el evento en la misma transacción.
    - `buscar` filtra por `id AND empresa_id`.
  - `AnulacionController`:
    - `POST /operaciones/{id}/anulacion` responde `200 OperacionResponse` y ignora cualquier body;
    - un id que no es UUID canónico da 404, igual que en `ConsultaController`;
    - sin empresa activa, 403 `ACCESO_DENEGADO`.
  - `ManejadorErroresOperaciones`: `EstadoInvalidoException` → **409** `ESTADO_INVALIDO` con el mensaje como `detail` (D1).
  - Sin migraciones: `ANULADA` y `ANULACION` ya están en los CHECK (V2, V3).
- **Logs:** `info` con el id y el número de la operación, nunca la cuenta.

### bff
- `POST /api/v1/operaciones/:id/anulacion` con `autorizar('ANULAR')` primero (sin ANULAR → 403 aunque el id sea inválido). Después, un id que no es UUID → 404 `OPERACION_NO_ENCONTRADA` sin llamar al servicio.
- `operacionesClient.anular(contexto, id)`:
  - Reenvía el JWT interno y `X-Correlation-Id`.
  - Reenvía **explícitamente** 403, 404 `OPERACION_NO_ENCONTRADA` y 409 `ESTADO_INVALIDO`, con su `detail`. Hoy `fallar()` solo reenvía 400, 403 y 422.
  - Un 5xx, un timeout o un cuerpo fuera de contrato dan 503.
  - La respuesta va filtrada por los campos de `Operacion`.

### frontend
- `ConsultaService.anular(id)` hace `POST /api/v1/operaciones/{id}/anulacion` sin body.
- `DetalleOperacion`:
  - `puedeAnular` se calcula sobre la operación cargada (sin estado optimista): `tieneFuncionalidad('ANULAR')`, estado ∈ {REGISTRADA, FIRMA_PARCIAL, FIRMADA}, `estadoCargo === 'SIN_CARGO'` y `fechaCurse` ≥ hoy en Chile;
  - botón "Anular operación" (`mat-stroked-button`, warn) bajo el encabezado.
- `ConfirmarAnulacionDialog` (MatDialog):
  - título "¿Anular la operación N° X?";
  - beneficiario y monto formateado, y el aviso "Esta acción no se puede deshacer";
  - botones "Cancelar" y "Anular";
  - cerrarlo con Esc o fuera del diálogo cuenta como cancelar.
- Al confirmar:
  - el botón queda deshabilitado durante la petición (un doble clic hace una sola llamada);
  - si todo va bien, snackbar "Operación N° X anulada" y recarga con el `Subject recarga` que ya existe;
  - un 409 muestra un snackbar con el `detail` y recarga;
  - 403, 404 y 503 muestran "No se pudo anular la operación. Intente nuevamente.";
  - un 401 no muestra nada (lo maneja el interceptor).
- `etiquetas.ts`: comprobar `ANULADA` y agregar `ESTADO_INVALIDO` a `MOTIVOS` ("Estado no válido"), porque una firma sobre una ANULADA deja `FIRMA_RECHAZADA` con ese detalle.

## Contratos
| Método y ruta | Body | Respuesta OK | Errores |
|---|---|---|---|
| `POST /api/v1/operaciones/{id}/anulacion` (BFF) · `POST /operaciones/{id}/anulacion` (servicio) | — (se ignora) | `200 Operacion` (estado `ANULADA`) | 401 `NO_AUTENTICADO` · 403 `SIN_FUNCIONALIDAD` · 404 `OPERACION_NO_ENCONTRADA` · 409 `ESTADO_INVALIDO` (D1) · 503 `SERVICIO_NO_DISPONIBLE` |

## Plan de tests
| Criterio / regla | Nivel | Test |
|---|---|---|
| RN-20: matriz estado × cargo; solo 3 estados con `SIN_CARGO` | unit | `OperacionAnulacionTest` (parametrizado) |
| Precedencia estado → cargo → fecha y textos (RECHAZADA/`EN_PROCESO` da el mensaje de estado) | unit | `OperacionAnulacionTest` |
| D3: fecha de ayer → "La fecha de curse ya pasó"; hoy y hoy+15 anulables | unit | `OperacionAnulacionTest` |
| E6: hoy a las 15:59, 16:00 y 23:59 → anulable | unit | `OperacionAnulacionTest` |
| Evento, versión, instante del `Clock`; grupo y datos de liberación conservados; `anular` inválido lanza | unit | `OperacionAnulacionTest` |
| RN-07 antes de leer, 404, 409, reintento único ante conflicto, versión leída | unit | `AnularOperacionUseCaseTest` |
| E1, E2a, E2b: ANULADA, evento, firmas conservadas, fuera de las bandejas | integ | `AnulacionIT` |
| E3/E4/E5: LIBERADA (APLICADO/PENDIENTE), RECHAZADA (RECHAZADO/EN_PROCESO), ANULADA, CADUCADA, FIRMADA/EN_PROCESO, vencida → 409 sin cambios | integ | `AnulacionIT` (parametrizado) |
| Segunda anulación → 409 "La operación está Anulada…", un solo evento | integ | `AnulacionIT` |
| E7: 403 sin ANULAR, 403 sin empresa activa, 401 sin token | integ | `AnulacionIT`, `SeguridadOperacionesIT` (ruta nueva) |
| E8: otra empresa (Pacífico), inexistente, `abc`, no canónico → 404 | integ | `AnulacionIT` |
| Body ignorado; timeout de la base → 503 | integ | `AnulacionIT` |
| E9: anular durante el cargo (latch en `CargoPort`) → 409 y LIBERADA/APLICADO | integ | `AnulacionConcurrenciaIT` |
| E9: la anulación gana → la liberación ve ANULADA, 0 llamadas al core | integ | `AnulacionConcurrenciaIT` |
| E9: anular durante la evaluación de poderes (latch en `PoderesPort`) → ANULADA; la firma responde `ESTADO_INVALIDO`, sin fila en `firma` | integ | `AnulacionConcurrenciaIT` |
| E9: dos anulaciones a la vez → una 200 y una 409; un evento | integ | `AnulacionConcurrenciaIT` |
| OpenAPI con la ruta nueva | integ | `OpenApiOperacionesIT` |
| BFF: 403 antes que el UUID, 401, 404 sin llamar, reenvío 403/404/409, 503 ante 5xx/timeout/fuera de contrato, campos filtrados, headers | bff | `anulacion.test.ts`, `operacionesClient.test.ts` |
| E10: matriz de visibilidad del botón (estado × cargo × ANULAR × vencida); cancelar/Esc; confirmar; 409; otros errores; 401 | unit | `detalle-operacion.spec.ts` |
| Diálogo: título, beneficiario, monto, aviso | unit | `confirmar-anulacion.spec.ts` |
| Servicio y etiquetas | unit | `consulta.service.spec.ts`, `etiquetas.spec.ts` (si existe) |
| E2E: Ana registra su propia operación (por la UI, con fecha futura), abre "Ver detalle", anula y ve Anulada con el evento en el historial | e2e | `frontend/e2e/anulacion.spec.ts` |

Los IT hacen avanzar el reloj entre los pasos, para que el orden del historial no dependa de un UUID aleatorio.

### Resultado (fase 4, 2026-12-16)
Todos los criterios del plan quedaron cubiertos y en verde:
- **ms-operaciones:** 276 unitarios (53 en `OperacionAnulacionTest`, 9 en `AnularOperacionUseCaseTest`) y 207 IT (20 en `AnulacionIT`, 5 en `AnulacionConcurrenciaIT`, más 1 nuevo en `SeguridadOperacionesIT` y 1 en `OpenApiOperacionesIT`).
- **BFF:** 375 tests (`anulacion.test.ts` y el bloque "anulación" de `operacionesClient.test.ts`).
- **Frontend:** 190 tests (bloque HU-07 de `detalle-operacion.spec.ts`, `consulta.service.spec.ts` y `hoy-chile.spec.ts`).
- **E2E:** 10/10, incluido `anulacion.spec.ts`. La liberación corrió por la rama "cargo inmediato" (16-12-2026, 13:09), con `docker compose down -v` antes.

Desviaciones menores respecto del diseño:
- Las pruebas del diálogo (título, beneficiario, monto, aviso, Cancelar, Esc y clic fuera) quedaron en `detalle-operacion.spec.ts`, porque se prueban a través del botón. No hay un `confirmar-anulacion.spec.ts` aparte.
- `AnulacionRepositoryPort` declara su propio `ConflictoDeVersionException` anidado, igual que los puertos de la firma y la liberación, para no acoplar un puerto con otro. El patrón de reintento es el mismo.
- "Hoy en Chile" en el frontend: nuevo `shared/fechas/hoy-chile.ts`, con un reloj inyectable (`RELOJ`).

## Tickets
1. TAV-BE-12a · ms-operaciones: dominio (`rechazoDeAnulacion`, `anular`, `Anulacion`, `EstadoInvalidoException`) y `AnularOperacionUseCase` con su puerto.
2. TAV-BE-12b · ms-operaciones: adaptador JDBC, controller, manejador (409), OpenAPI y tests de integración y concurrencia.
3. TAV-BFF-07 · Ruta, cliente (reenvío del 404 y del 409) y tests.
4. TAV-FE-07 · Servicio, botón, diálogo de confirmación y etiquetas.
5. TAV-QA-05 · E2E `anulacion.spec.ts`. Registra su propia operación y no la firma, para no competir por el TOTP con los specs de firma y liberación. Navega por el id, no por la primera fila.
6. Readme: F6, §2.2, §4 (YAML), tabla de errores (409 de la anulación), backlog, Gherkin de HU-07 y nota para HU-08.

## Dudas y supuestos
**Decisiones de Marco (puerta 1, 2026-12-16):**
- **D1 · HTTP:** `ESTADO_INVALIDO` en la anulación es **409 Conflict**, como dice la tabla de errores del readme. Corrige el 422 del issue. Las demás reglas de negocio siguen en 422.
- **D2 · Motivo:** no se pide. El diálogo solo confirma, y el evento guarda quién anuló y cuándo.
- **D3 · Vencidas:** **no** se anula una operación con fecha de curse anterior a hoy en Chile (409 "La fecha de curse ya pasó"). Queda para la caducidad de HU-08, y el botón no aparece.
- **D4 · Quién:** cualquier usuario con `ANULAR` en la empresa activa (RN-07), aunque no la haya registrado.
- **D5 · LIBERADA con cargo PENDIENTE:** no se anula. En palabras de Marco: *"si el proceso que debe procesar el cargo no se ejecuta, esa operacion va a quedar en estado liberada y al fin del dia será caducada ya que no se completó el proceso."* → **Para HU-08:** la caducidad de las 23:30 también debe caducar las LIBERADA con el cargo `PENDIENTE` y fecha de curse de hoy. Amplía F7, que hoy solo menciona REGISTRADA, FIRMA_PARCIAL y FIRMADA.
- **D6 · Detalle:** la anulación se ve solo en el historial (con nombre, RUT y fecha), sin un bloque aparte.

**Supuestos (técnicos):**
- S1: ante un conflicto de versión, un reintento con relectura, como en la firma y la liberación. Si la operación sigue siendo anulable, se anula; si no, 409.
- S2: anular no llama a ningún servicio externo. Solo se anula con `SIN_CARGO`, así que no hay cargo que reversar.
- S3: la respuesta del servicio es el mismo `OperacionResponse` del registro.
- S4: la segunda anulación de una ANULADA responde 409 "La operación está Anulada y no se puede anular". No es idempotente. Si el BFF cortó por timeout después de que el servicio confirmara, el detalle recargado ya muestra Anulada.
- S5: una firma rechazada (`SIN_PODERES`, `MONTO_EXCEDIDO`) que se evaluó antes de la anulación y se registra después deja su `FIRMA_RECHAZADA` en el historial, después de ANULACION y con el estado que leyó. Es el comportamiento de HU-04 (todos los rechazos van al historial, sin control de versión), y la anulación no lo cambia. Queda como riesgo documentado.
- S6: un `DataAccessException` genérico en el servicio da 500 (patrón de `OperacionJdbc`), y el BFF lo convierte en 503.
- **Para HU-08:** el job de caducidad debe usar el mismo control de versión, para no pisar una anulación concurrente.
