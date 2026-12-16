# HU-08 · Caducidad automática a las 23:30
Issue: #13 · Rama: hu-08-caducidad · Reglas: RN-21 (y RN-20/D5 de HU-07) · Depende de: HU-03 (registro), HU-05 (estado del cargo), HU-07 (patrón de control de versión)

## Alcance
**Entra**
- Job `@Scheduled` en ms-operaciones, todos los días a las **23:30 de Chile** (`America/Santiago`), con **ShedLock**: con varias instancias, se ejecuta una sola vez.
- Caducan, con fecha de curse **hoy o anterior** (P3):
  - REGISTRADA, FIRMA_PARCIAL y FIRMADA con el cargo `SIN_CARGO`;
  - **LIBERADA con el cargo `PENDIENTE`** (decisión D5 de HU-07, reconfirmada por Marco el 2026-12-16): el cargo programado no llegó a ejecutarse.
- Pasan a **CADUCADA** y cada una deja el evento `CADUCIDAD` en el historial, sin usuario (el detalle lo muestra como "Proceso automático").
- Migración `V5__shedlock.sql` (tabla estándar de ShedLock) y dependencias `shedlock-spring` y `shedlock-provider-jdbc-template`.
- La hora del cron se puede cambiar por configuración (`tav.caducidad.cron`, por defecto `0 30 23 * * *`), para poder mostrarlo en el video sin esperar a las 23:30 (S4).

**No entra**
- Una FIRMADA con el cargo `EN_PROCESO` (P2): el resultado del cargo es incierto y puede haber dinero cargado. Queda para la conciliación, que no se construye (riesgo ya documentado en HU-05).
- LIBERADA con el cargo APLICADO, RECHAZADA, ANULADA ni CADUCADA.
- Una operación con fecha de curse futura.
- Endpoints nuevos, cambios en el BFF y pantallas nuevas: la consulta (HU-06) ya muestra el estado Caducada y el evento Caducidad.
- Un proceso de recuperación al arrancar: las rezagadas caducan en la siguiente ejecución de las 23:30 (P3).
- HU-09 (cargo programado de las 08:00), opcional por ADR-0001.

## Criterios de aceptación (propuestos)
```gherkin
Característica: Caducidad automática a las 23:30 (HU-08)

  Escenario: E1 · Caducan las operaciones del día no liberadas
    Dado operaciones de hoy en REGISTRADA, FIRMA_PARCIAL y FIRMADA con el cargo SIN_CARGO
    Cuando se ejecuta la caducidad a las 23:30
    Entonces las tres quedan CADUCADA, con la versión + 1 y actualizado_en = el instante del Clock al iniciar la corrida
    Y cada una tiene un evento CADUCIDAD (estado anterior → CADUCADA) sin usuario y sin detalle
    Y las firmas y el grupo de firma se conservan

  Escenario: E2 · Caduca una LIBERADA con el cargo programado sin ejecutar (D5)
    Dado una operación de hoy LIBERADA con el cargo PENDIENTE
    Cuando se ejecuta la caducidad
    Entonces queda CADUCADA con el cargo SIN_CARGO (P1)
    Y su evento CADUCIDAD lleva el detalle CARGO_NO_EJECUTADO, que el detalle muestra como "Cargo no ejecutado" (P4)
    Y se conservan quién liberó y cuándo

  Escenario: E3 · No caducan
    Dado operaciones de hoy LIBERADA con cargo APLICADO, RECHAZADA, ANULADA, CADUCADA y FIRMADA con cargo EN_PROCESO
    Y una REGISTRADA con fecha de curse mañana
    Cuando se ejecuta la caducidad
    Entonces ninguna cambia (estado, cargo, versión, actualizado_en e historial intactos)

  Escenario: E4 · Rezagadas (P3)
    Dado una REGISTRADA con fecha de curse de ayer (la caducidad de ayer no corrió)
    Cuando se ejecuta la caducidad de hoy
    Entonces queda CADUCADA

  Escenario: E5 · Hora de Chile
    Dado que la caducidad se programa con la zona America/Santiago
    Entonces el cron se dispara a las 23:30 de Chile, en horario de verano y de invierno
    Y "hoy" es la fecha de Chile de un único instante del Clock tomado al iniciar la corrida (si la corrida cruza las 00:00, no cambia)
    Y si el cambio de hora de abril repite las 23:30, la segunda corrida no caduca nada (idempotencia)

  Escenario: E6 · Una sola ejecución con varias instancias (ShedLock)
    Dado que la caducidad ya tiene tomado el bloqueo "caducidad"
    Cuando otra instancia intenta ejecutarla
    Entonces la segunda no hace nada

  Escenario: E7 · Concurrencia con la anulación, la firma y la liberación
    Dado que otra acción cambió una operación entre la lectura y el guardado de la caducidad
    Entonces la caducidad relee una vez y decide con el estado nuevo:
      ANULADA → no caduca; FIRMA_PARCIAL o FIRMADA sin cargo → caduca; FIRMADA con cargo EN_PROCESO → no caduca
    Y si la caducidad ganó, la anulación posterior responde 409 "La operación está Caducada y no se puede anular"
    Y la firma o la liberación posterior responden ESTADO_INVALIDO, sin llamar al core

  Escenario: E8 · Una falla no detiene el proceso
    Dado que guardar una operación falla (por ejemplo, un timeout de la base)
    Entonces esa operación sigue igual (si falla el evento después del UPDATE, se revierten los dos), se registra el error y el resto se caduca
    Y si falla la lectura de candidatas, se registra el error y el job termina sin lanzar la excepción
    Y al terminar se registra en el log cuántas caducaron, cuántas se omitieron por concurrencia y cuántas fallaron
```

## Diseño por capa
### ms-operaciones
- **Dominio `Operacion`:**
  - `esCaducable(ahora)`: fecha de curse ≤ hoy en Chile y además
    (REGISTRADA, FIRMA_PARCIAL o FIRMADA con cargo `SIN_CARGO`) o (LIBERADA con cargo `PENDIENTE`).
  - `caducar(ahora)` devuelve `Caducidad(operacion, evento)` (record, como `Anulacion`):
    - estado CADUCADA, versión + 1 y `actualizadoEn` = ahora (truncado a microsegundos);
    - con LIBERADA/PENDIENTE, el cargo pasa a `SIN_CARGO` (P1) y el evento lleva el detalle `CARGO_NO_EJECUTADO` (P4); en los demás casos el cargo no cambia y el detalle es null;
    - conserva el grupo, `usuarioLiberacionId` y `liberadaEn`;
    - evento `CADUCIDAD` (estado anterior → CADUCADA), con `usuarioId` null;
    - si no es caducable, lanza `IllegalStateException`.
- **Aplicación:** `CaducarOperacionesUseCase.ejecutar()` devuelve `ResultadoCaducidad(caducadas, omitidas, fallidas)`:
  1. toma **un único** `ahora = reloj.instant()` para toda la corrida (fecha de Chile, `actualizadoEn` y `ocurridoEn`); pide `candidatas(hoy)` (solo ids, en una lectura);
  2. por cada candidata: `buscar(id)` → `esCaducable` → `guardar(caducidad, versionLeida)`;
  3. ante `ConflictoDeVersionException`, **un reintento** con relectura (patrón de HU-05 y HU-07). Si sigue sin poder guardar, o al releer ya no es caducable (o ya no existe), cuenta como **omitida** (un solo contador para los dos casos; el log por operación distingue el motivo);
  4. cualquier otra excepción en una operación cuenta como fallida, se registra con `LOG.error` (id, sin cuentas) y se sigue con la siguiente (E8).
  - Sin autorización: lo invoca el job, no un usuario.
  - Puerto `CaducidadRepositoryPort`: `candidatas(LocalDate hoy)`, `buscar(UUID)` y `guardar(Caducidad, int versionLeida)`. Cada método es una transacción propia (ADR-0005), con su propio `ConflictoDeVersionException`.
- **Infraestructura:**
  - `CaducidadRepositoryAdapter` (JDBC, `statement_timeout` como los demás):
    - `candidatas`: `SELECT id FROM operacion WHERE fecha_curse <= ? AND ((estado IN ('REGISTRADA','FIRMA_PARCIAL','FIRMADA') AND estado_cargo = 'SIN_CARGO') OR (estado = 'LIBERADA' AND estado_cargo = 'PENDIENTE')) ORDER BY fecha_curse, numero`. Usa el índice `idx_operacion_curse_estado`.
    - `guardar`: `UPDATE operacion SET estado = 'CADUCADA', estado_cargo = ?, actualizado_en = ?, version = ? WHERE id = ? AND version = ? AND (<misma condición de estado y cargo>)` + el evento en la misma transacción. 0 filas → conflicto.
  - `infrastructure.scheduling.CaducidadJob`:
    - `@Scheduled(cron = "${tav.caducidad.cron:0 30 23 * * *}", zone = "America/Santiago")`;
    - `@SchedulerLock(name = "caducidad", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")`;
    - llama al caso de uso y registra el resumen con `LOG.info`. Si el caso de uso lanza (por ejemplo, falla `candidatas`), registra `LOG.error` y no propaga.
  - `ShedLockConfig` (siempre activa): `@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")` y `LockProvider` `JdbcTemplateLockProvider` con `usingDbTime()` y la tabla `operaciones.shedlock`.
  - `SchedulingConfig`: `@EnableScheduling`, condicionada a `tav.jobs.habilitados` (por defecto true; apaga todos los jobs del servicio). Los IT la desactivan y llaman al job **a través del proxy de Spring**, así que el `@SchedulerLock` sí se aplica. Antes de cada IT se vence el bloqueo de `shedlock`, para que `lockAtLeastFor` no se salte la segunda llamada.
  - `V5__shedlock.sql`: `CREATE TABLE shedlock (name VARCHAR(64) PRIMARY KEY, lock_until TIMESTAMPTZ NOT NULL, locked_at TIMESTAMPTZ NOT NULL, locked_by VARCHAR(255) NOT NULL)`. No modifica datos (ADR-0004).
  - Sin cambios en los CHECK: `CADUCADA` y `CADUCIDAD` ya existen (V2, V3).
- **Logs:** resumen con los tres contadores; por operación, solo el id y el número.

### bff
Sin cambios: la consulta ya entrega el estado y el historial.

### frontend
- `etiquetas.ts`: agregar `CARGO_NO_EJECUTADO: 'Cargo no ejecutado'` a `MOTIVOS` (P4). El resto ya existe: `CADUCADA` → "Caducada", `CADUCIDAD` → "Caducidad", y un usuario null → "Proceso automático".

## Contratos
Sin endpoints nuevos ni modificados, y no se expone ningún endpoint para disparar el job. Cambio de datos visible en `GET /operaciones/{id}`: un evento `CADUCIDAD` con `usuarioId: null` y `detalle` null o `CARGO_NO_EJECUTADO`. La descripción de `detalle` en el readme §4 se amplía con ese código.

## Plan de tests
| Criterio / regla | Nivel | Test |
|---|---|---|
| RN-21/D5: matriz estado × cargo × fecha (ayer, hoy, mañana) para `esCaducable` | unit | `OperacionCaducidadTest` (parametrizado) |
| `caducar`: estado, versión, instante, evento sin usuario, detalle null o `CARGO_NO_EJECUTADO`, cargo PENDIENTE → SIN_CARGO, grupo y liberación conservados; no caducable lanza | unit | `OperacionCaducidadTest` |
| Fecha de Chile: 23:30 del 15 en Chile (02:30 UTC del 16) → "hoy" es el 15 | unit | `OperacionCaducidadTest` |
| Caso de uso: contadores, un reintento ante conflicto, omitida si ya no es caducable, fallida sin cortar el proceso | unit | `CaducarOperacionesUseCaseTest` |
| E1, E2, E3, E4 contra PostgreSQL (historial, versión, firmas conservadas, no candidatas intactas) | integ | `CaducidadIT` |
| E5: cron y zona leídos de la anotación; próximo disparo a las 23:30 de Chile en verano e invierno | unit | `CaducidadJobTest` (`CronExpression` con `America/Santiago`) |
| E6: con el bloqueo tomado, el job no ejecuta; la fila `caducidad` queda en `shedlock` | integ | `CaducidadIT` |
| E7: anulación entre la lectura y el guardado → no caduca; caducidad primero → la anulación responde 409 "Caducada" | integ | `CaducidadConcurrenciaIT` |
| E8: timeout de la base en una operación → las demás caducan | unit + integ | `CaducarOperacionesUseCaseTest`, `CaducidadIT` |
| Migración V5 aplicada y `ddl-auto: validate` sin errores | integ | `MsOperacionesApplicationIT` (arranque) |
| Etiqueta `CARGO_NO_EJECUTADO` en el historial | unit | `detalle-operacion.spec.ts` |

**Casos agregados por el analista-qa:**
| Caso | Nivel | Test |
|---|---|---|
| Matriz completa 7 estados × 6 cargos × {ayer, hoy, mañana} | unit | `OperacionCaducidadTest` |
| 23:59:59 y 00:00:00; el mismo "hoy" en verano (02:30Z, -03) e invierno (03:30Z, -04) | unit | `OperacionCaducidadTest` |
| Cron: `next()` el 2027-04-03 (23:30 repetidas) y el 2027-09-04; anotación con zona, placeholder y `@SchedulerLock(name="caducidad")` | unit | `CaducidadJobTest` |
| Un único instante por corrida aunque el `Clock` avance | unit | `CaducarOperacionesUseCaseTest` |
| Reintento: conflicto → relectura caducable → OK; conflicto + conflicto → omitida (2 guardados); conflicto → relectura no caducable → omitida (sin segundo guardado) | unit | `CaducarOperacionesUseCaseTest` |
| Falla `candidatas` → el job registra el error y no lanza; falla `buscar` de una → fallida y sigue | unit | `CaducarOperacionesUseCaseTest`, `CaducidadJobTest` |
| Idempotencia: segunda corrida (0, 0, 0), sin eventos nuevos | integ | `CaducidadIT` |
| `UPDATE` defensivo: misma versión pero estado no caducable → conflicto, sin evento | integ | `CaducidadIT` |
| Falla el evento después del UPDATE → rollback (estado y versión intactos) | integ | `CaducidadIT` |
| Timeout determinista: fila bloqueada con `FOR UPDATE` en otra conexión → (2, 0, 1) | integ | `CaducidadIT` |
| ShedLock por el proxy: con el bloqueo tomado no hace nada; sin él corre y deja la fila | integ | `CaducidadIT` |
| Rezagadas: LIBERADA/PENDIENTE de ayer caduca con `CARGO_NO_EJECUTADO`; FIRMADA/EN_PROCESO de ayer no cambia | integ | `CaducidadIT` |
| Log del resumen sin cuentas completas | integ | `CaducidadIT` (`OutputCaptureExtension`) |
| Concurrencia con firma (relee y caduca con FIRMA_PARCIAL), liberación (EN_PROCESO → omitida; caducidad primero → la liberación rechaza sin llamar al core) y anulación (en los dos sentidos) | integ | `CaducidadConcurrenciaIT` |
| `GET /operaciones/{id}` de una caducada: `CADUCIDAD` con `usuarioId` null y `detalle` `CARGO_NO_EJECUTADO` | integ | `CaducidadIT` |
| Historial: "Caducidad", "Proceso automático" y "Cargo no ejecutado" | unit | `detalle-operacion.spec.ts` |

No hay E2E nuevo: el job corre a las 23:30 y no se expone ningún endpoint para dispararlo. El E2E existente sigue cubriendo la consulta.

## Tickets
1. TAV-BE-13a · ms-operaciones: dominio (`esCaducable`, `caducar`, `Caducidad`) y `CaducarOperacionesUseCase` con su puerto.
2. TAV-BE-13b · ms-operaciones: dependencias de ShedLock, `V5__shedlock.sql`, adaptador JDBC, `SchedulingConfig`, `CaducidadJob` y tests de integración y concurrencia.
3. TAV-FE-08 · Etiqueta `CARGO_NO_EJECUTADO` y su test.
4. Readme: F7, RN-21, diagrama de estados (LIBERADA → CADUCADA y etiquetas), §2.2 y §2.4 (jobs), §3.2 (`shedlock`), §2.6 (incluida la línea "solo operaciones de hoy"), §4 (`detalle`), §1.4 (la semilla caduca a las 23:30 de su fecha de curse: `docker compose down -v` antes de una demo o del E2E), backlog, §5 (Gherkin de HU-08) y TAV-DB-01. El issue #13 dice "solo fecha = hoy" y "una LIBERADA de hoy no cambia": lo corrigen D5 y P3, y se anota en el PR.

## Dudas y supuestos
**Preguntas para Marco (puerta 1), con la opción recomendada:**
- **P1 · Cargo de una LIBERADA/PENDIENTE al caducar:** recomiendo pasarlo a `SIN_CARGO`, porque nunca se cargó y ya no está programado. Si se dejara en PENDIENTE, un futuro job de cargo programado (HU-09) tendría que excluir las CADUCADA.
- **P2 · FIRMADA con cargo `EN_PROCESO` a las 23:30:** recomiendo **no** caducarla, porque puede haber dinero cargado. Queda para la conciliación.
- **P3 · Rezagadas:** recomiendo caducar también las de fecha de curse **anterior** a hoy que sigan pendientes (por ejemplo, si el servicio estaba caído a las 23:30, o la semilla de días anteriores). Es coherente con la D3 de HU-07: "las vencidas quedan para la caducidad". Sin recuperación al arrancar: caducan en la siguiente ejecución.
- **P4 · Detalle del evento:** recomiendo null para las no liberadas y `CARGO_NO_EJECUTADO` ("Cargo no ejecutado") para las LIBERADA/PENDIENTE, para que el historial explique por qué caducó una operación liberada.

**Supuestos técnicos:**
- S1: una transacción por operación (ADR-0005) y control de versión con el `UPDATE` defensivo de HU-07. Un set-based `UPDATE` único sería más corto, pero dejaría la regla solo en SQL.
- S2: el job no tiene presupuesto de tiempo. El volumen de un día es acotado, y `lockAtMostFor = 10 min` libera el bloqueo si la instancia muere a mitad de camino.
- S3: ShedLock usa la hora de la base (`usingDbTime()`) para el bloqueo. La regla de negocio usa el `Clock` inyectado.
- S4: `tav.caducidad.cron` permite adelantar la hora en una demo. No se agrega a `docker-compose.yml` ni a `.env.example`.
- S5: sin semilla nueva. La semilla de demo envejece sola: sus operaciones caducan a las 23:30 de su fecha de curse. Ya hoy vencen y salen de las bandejas; con esta HU además quedan CADUCADA. Se documenta `docker compose down -v` antes de grabar o de correr el E2E.
- S6: a las 23:30 la única carrera real es con la anulación (desde las 16:00 la firma y la liberación ya rechazan las operaciones de hoy). Con el cron adelantado (S4) también hay carreras con la firma y la liberación; están cubiertas por E7.
- S7: si el job no corre (servicio caído a las 23:30), las rezagadas caducan en la siguiente ejecución y solo queda en los logs. Riesgo aceptado, sin alertas (no hay monitoreo en el alcance).

## Resultado (fase 4)
Aprobada por Marco el 2026-12-16, con las recomendaciones de P1 a P6 (más P5: el cron adelantado se acepta solo para la demo, sin guardia; P6: después de la caducidad, la anulación responde 409 "La operación está Caducada y no se puede anular").

**Desviaciones respecto del diseño**
- `V5__shedlock.sql` usa columnas `timestamp` (sin zona) y no `timestamptz`: ShedLock con `usingDbTime()` escribe y compara `timezone('utc', CURRENT_TIMESTAMP)`, que es un `timestamp` en UTC. Es la DDL estándar de ShedLock para PostgreSQL.
- ShedLock **6.11.0**: la rama 7.x exige Spring 7 / Boot 4.
- Los IT no borran la fila de `shedlock` entre tests: ShedLock recuerda que ya la insertó y desde entonces solo intenta un `UPDATE`, así que se vence su `lock_until`.
- `CronExpression` de Spring dispara **dos veces** las 23:30 del cambio de hora de abril (-03 y -04). La segunda corrida no encuentra candidatas (idempotencia, `CaducidadIT`).

**Cambios por la revisión adversarial**
- La propiedad que apaga el scheduling se llama `tav.jobs.habilitados` (apaga todos los jobs, no solo la caducidad).
- La lectura de candidatas usa su propio `statement_timeout` (`tav.caducidad.timeout-candidatas`, 10 s): no tiene límite inferior de fecha (P3) y con años de historia superaría 1 s todos los días.
- El readme §2.4 documenta cómo ver la caducidad en una demo sin esperar a las 23:30 (instancia extra con `TAV_CADUCIDAD_CRON`).
