# HU-06 · Consultar operaciones y ver detalle con historial
Issue: #11 · Rama: `hu-06-consulta-operaciones` · Reglas: RN-07, RN-22 · Depende de: HU-03 (registro). Usa los datos de HU-04 (firmas) y HU-05 (liberación).

## Alcance
**Entra:**
- **ms-operaciones:**
  - `GET /operaciones?estado=&desde=&hasta=&pagina=&tamano=`: listado paginado de la empresa activa, con filtros opcionales.
  - `GET /operaciones/{id}`: detalle con los datos, las firmas aceptadas y el historial completo. Otra empresa o un id inexistente → 404.
  - `POST /operaciones` agrega la cabecera `Location: /operaciones/{id}` (el readme la dejó pendiente "hasta que exista el GET").
  - Solo lectura: sin migraciones nuevas.
- **ms-usuarios (D2):** `GET /empresas/{empresaId}/usuarios` → `[{id, rut, nombre}]` de los usuarios vinculados a la empresa, también los inactivos (los nombres del historial no deben desaparecer). Solo para un JWT cuya empresa activa sea `{empresaId}` (403 `ACCESO_DENEGADO`).
- **BFF:** `GET /api/v1/operaciones` y `GET /api/v1/operaciones/{id}` con `autorizar('CONSULTAR')`. El detalle se completa con el nombre y el RUT de cada usuario (registro, firmas, historial, liberación).
- **frontend:** `/consulta` (reemplaza "en construcción") con filtros, tabla y paginador; `/consulta/:id` con el detalle, las firmas y el historial. Cuentas **completas**, sin enmascarar (decisión D4; corrige el alcance del issue).
- **readme:** F5, §2.2, §4 (paths y schemas nuevos, `Location`), estado de implementación, demo y backlog.

**No entra:**
- La anulación desde el detalle (HU-07) ni la selección de empresa (HU-02 completa): la empresa activa sigue siendo la primera.
- Exportar (CSV/PDF), buscar por texto o por beneficiario, y ordenar por columna.
- El estado del cargo en el core en tiempo real (`GET /cargos/{id}`): se muestra el `estadoCargo` guardado.

## Criterios de aceptación
Los del issue, formalizados como Gherkin **propuestos**:
```gherkin
Característica: Consulta de operaciones (HU-06)

  Antecedentes:
    Dado la empresa "Inversiones Los Robles SpA" con operaciones en varios estados
    Y la empresa "Comercial Pacífico Ltda." con al menos una operación

  Escenario: E1 · El listado muestra solo la empresa activa
    Dado Ana inició sesión (empresa activa Los Robles, con CONSULTAR)
    Cuando abre la consulta sin filtros
    Entonces ve solo operaciones de Los Robles, por número de operación descendente (la última registrada primero)
    Y la cuenta cargo aparece completa (decisión D4)
    Y una operación de Comercial Pacífico en el mismo estado no aparece ni cuenta en el total

  Escenario: E2 · Filtro por estado
    Cuando Ana filtra por estado "FIRMADA"
    Entonces todas las operaciones del listado están FIRMADAS

  Escenario: E3 · Filtro por rango de fechas
    Cuando Ana filtra desde el día D1 hasta el día D2
    Entonces solo ve operaciones con fecha de curse entre D1 y D2, ambos incluidos
    Y puede indicar solo "desde" o solo "hasta"

  Escenario: E4 · Rango inválido
    Cuando pide un rango con "desde" posterior a "hasta"
    Entonces recibe 400 "SOLICITUD_INVALIDA" con el error "RANGO_INVALIDO"

  Escenario: E5 · Detalle de una operación firmada en conjunto
    Dado una operación firmada por Carla y Diego, completada con el grupo "Directorio"
    Cuando Ana abre su detalle
    Entonces ve las dos firmas, con nombre, RUT y fecha de cada una
    Y el grupo "Directorio" como grupo que completó la firma
    Y el historial contiene el registro y las dos firmas, en orden cronológico y con quién hizo cada paso

  Escenario: E6 · Detalle de otra empresa
    Cuando Ana pide el detalle de una operación de Comercial Pacífico
    Entonces recibe 404 "OPERACION_NO_ENCONTRADA", igual que con un id inexistente

  Escenario: E7 · Sin la funcionalidad CONSULTAR
    Dado un usuario sin CONSULTAR en la empresa activa
    Cuando pide el listado o el detalle
    Entonces recibe 403 "SIN_FUNCIONALIDAD", tanto en el BFF como en ms-operaciones
    Y no ve la opción "Consultar" en el menú

  Escenario: E8 · Detalle de una operación rechazada por el core
    Dado una operación que Ana intentó liberar y el core rechazó por saldo insuficiente
    Cuando Ana abre su detalle
    Entonces ve quién intentó liberarla y cuándo, el estado de cargo "RECHAZADO" y el motivo "SALDO_INSUFICIENTE"
    Y el historial termina con el evento "Rechazo del core"

  Escenario: E9 · Detalle de una operación liberada con cargo programado o indeterminado
    Dado una operación LIBERADA con fecha futura (cargo PENDIENTE)
    Entonces el detalle muestra "Cargo programado" y quién la liberó
    Y si el cargo quedó EN_PROCESO (la reversa falló), muestra "Cargo en verificación" (decisión de HU-05)

  Escenario: E10 · Consultar no modifica nada (RN-22)
    Cuando Ana consulta el listado y el detalle
    Entonces la versión y la fecha de actualización de la operación no cambian
```

## Diseño por capa
### ms-operaciones
- **Dominio:** sin cambios en `Operacion`. Nuevo record `FiltroConsulta(estado, desde, hasta, pagina, tamano)` que valida en su constructor: `desde ≤ hasta`, rango ≤ 366 días, `pagina ≥ 0`, `tamano` de 1 a 50 (por defecto 20). Los errores se acumulan en `SolicitudInvalidaException` con `errores[]` (`VALOR_INVALIDO`, `RANGO_INVALIDO`).
- **Aplicación:**
  - `ConsultarOperacionesUseCase.listar(SolicitanteConsulta, FiltroConsulta) → Pagina<Operacion>`;
  - `ConsultarOperacionesUseCase.detalle(SolicitanteConsulta, UUID) → DetalleOperacion(operacion, firmas, historial)`; vacío → `OperacionNoEncontradaException` (404).
  - Ambos exigen `CONSULTAR` en la empresa activa (`SinFuncionalidadException` → 403), igual que la firma y la liberación (RN-07, segunda validación).
  - Puerto `ConsultaRepositoryPort` (`listar`, `detalle`) y record `Pagina<T>(contenido, pagina, tamano, totalElementos)`.
- **Persistencia:** `ConsultaRepositoryAdapter` con JDBC y `OperacionJdbc` (ADR-0005), transacción de solo lectura con `statement_timeout` de 1 s. Un timeout de la base → 503 `SERVICIO_NO_DISPONIBLE`.
  - Listado: `WHERE empresa_id = ? [AND estado = ?] [AND fecha_curse BETWEEN ? AND ?] ORDER BY numero DESC LIMIT ? OFFSET ?`, más un `count(*)` con el mismo filtro. Usa `idx_operacion_empresa_estado`.
  - Detalle: la operación filtrada por `id` **y** `empresa_id`; sus firmas por `firmado_en`; su historial por `ocurrido_en`, con el `REGISTRO` siempre primero y después por `id`. Las semillas insertan el registro y la firma con el mismo `now()`, y los ids son aleatorios: sin el desempate, el orden cambiaría entre lecturas.
  - El listado y el `count` van en la misma transacción de solo lectura con `REPEATABLE_READ`, para que el total y la página vean el mismo snapshot (revisión adversarial, hallazgo 5).
- **Web:** `ConsultaController`:
  - `GET /operaciones` lee los parámetros como texto y los valida en el dominio, para devolver todos los errores por campo juntos;
  - `GET /operaciones/{id}`: un id que no es UUID → 404 `OPERACION_NO_ENCONTRADA` (no se distingue de uno inexistente).
  - DTOs `PaginaOperacionesResponse`, `OperacionResumenResponse` y `OperacionDetalleResponse` (fechas con el offset de Chile).
- `OperacionesController.registrar` agrega `Location`.

### ms-usuarios (D2)
- `GET /empresas/{empresaId}/usuarios`: caso de uso `UsuariosDeEmpresaUseCase` y consulta a `usuario` + `usuario_empresa` (sin filtrar por `activo`), ordenados por nombre.
- Exige que el `empresaId` del JWT interno sea el del path y que tenga `CONSULTAR` (403 `ACCESO_DENEGADO`): expone el RUT y el nombre de los colegas, así que se valida en las dos capas. El token de servicio no sirve (fail-closed, ADR-0003). Responde solo `id`, `rut` y `nombre`.

### bff
- `GET /api/v1/operaciones`: valida la query con una validación manual en `domain/consulta.ts` (mismas reglas que ms-operaciones; zod no aporta para una query de strings sueltos) (`estado` del enum, un solo valor: repetido → 400; `desde`/`hasta` `yyyy-MM-dd` y fecha real; `pagina`/`tamano` enteros) → 400 `SOLICITUD_INVALIDA` con `errores[]`. Reenvía solo los parámetros conocidos.
- `GET /api/v1/operaciones/:id`: `:id` con formato UUID, si no → 404 `OPERACION_NO_ENCONTRADA` sin llamar al servicio. Pide el detalle y, en paralelo, los usuarios de la empresa (D2). Agrega a cada `usuarioId` un objeto `{id, rut, nombre}`. Si ms-usuarios falla (timeout, 5xx, 403) o un usuario no está en la lista, el detalle se responde igual, con `nombre: null` (degradación, no 503); en las firmas el RUT sale de `rutFirmante`. Los eventos sin usuario (jobs) no se buscan y quedan con `usuario: null`. Si falla ms-operaciones → 503.
- Ambas con `autorizar('CONSULTAR')`; delegado o apoderado. El `:id` se declara después de `/bandeja-firma` y `/bandeja-liberacion`.
- `POST /api/v1/operaciones` reenvía `Location: /api/v1/operaciones/{id}`.

### frontend
- `features/consulta/`:
  - `consulta-operaciones` (`/consulta`): formulario de filtros (estado `mat-select` con "Todos", desde/hasta con el datepicker y el adaptador de Chile), tabla (número, fecha de curse, beneficiario, banco, cuenta cargo completa, monto, estado) y `mat-paginator`. Los filtros y la página van en la query string, para que "volver" desde el detalle conserve el listado.
  - `detalle-operacion` (`/consulta/:id`): datos de la operación, estado y estado de cargo (con el motivo de rechazo), firmas (nombre, RUT, resultado, grupo, fecha), liberación (quién y cuándo) e historial como línea de tiempo. 404 → mensaje "Operación no encontrada" con enlace al listado.
  - `consulta.service.ts` y `consulta.model.ts`. Etiquetas legibles de estados y eventos.
- Rutas con `funcionalidadGuard('CONSULTAR')`.
- El mensaje de éxito del registro enlaza al detalle de la operación creada.

## Contratos
**ms-operaciones** (internos, readme §2.2):

| Método y ruta | Respuesta OK | Errores |
|---|---|---|
| `GET /operaciones?estado=&desde=&hasta=&pagina=&tamano=` | `200 {contenido: [OperacionResumen], pagina, tamano, totalElementos, totalPaginas}` | 400 `SOLICITUD_INVALIDA` (`errores[]`: `VALOR_INVALIDO`, `RANGO_INVALIDO`) · 403 `SIN_FUNCIONALIDAD` / `ACCESO_DENEGADO` · 503 |
| `GET /operaciones/{id}` | `200 OperacionDetalle` | 403 · 404 `OPERACION_NO_ENCONTRADA` · 503 |

**ms-usuarios** (D2): `GET /empresas/{empresaId}/usuarios` → `200 [{id, rut, nombre}]` · 403 `ACCESO_DENEGADO`.

**BFF** (readme §4): las mismas rutas bajo `/api/v1`, con 401 `NO_AUTENTICADO` además.

```yaml
OperacionResumen:
  type: object
  properties:
    id: { type: string, format: uuid }
    numero: { type: integer, format: int64 }
    cuentaCargo: { type: string, description: Completa; la consulta no la enmascara (D4) }
    nombreBeneficiario: { type: string }
    bancoAbonoNombre: { type: string }
    monto: { type: integer, format: int64 }
    fechaCurse: { type: string, format: date }
    estado: { $ref: '#/components/schemas/EstadoOperacion' }
    estadoCargo: { type: string, enum: [SIN_CARGO, PENDIENTE, EN_PROCESO, APLICADO, RECHAZADO, REVERSADO] }
PaginaOperaciones:
  type: object
  properties:
    contenido: { type: array, items: { $ref: '#/components/schemas/OperacionResumen' } }
    pagina: { type: integer, description: Desde 0 }
    tamano: { type: integer }
    totalElementos: { type: integer, format: int64 }
    totalPaginas: { type: integer }
UsuarioRef:
  type: object
  description: En el BFF; ms-operaciones solo entrega el id
  properties:
    id: { type: string, format: uuid }
    rut: { type: string, nullable: true }
    nombre: { type: string, nullable: true, description: null si ms-usuarios no respondió }
OperacionDetalle:
  allOf:
    - $ref: '#/components/schemas/Operacion'
    - type: object
      properties:
        grupoFirmaCompleta: { type: string, nullable: true }
        motivoRechazo: { type: string, nullable: true, enum: [SALDO_INSUFICIENTE, CUENTA_BLOQUEADA, TIMEOUT_CORE] }
        usuarioRegistro: { $ref: '#/components/schemas/UsuarioRef' }
        usuarioLiberacion: { allOf: [{ $ref: '#/components/schemas/UsuarioRef' }], nullable: true }
        liberadaEn: { type: string, format: date-time, nullable: true }
        firmas:
          type: array
          items:
            type: object
            properties:
              usuario: { $ref: '#/components/schemas/UsuarioRef' }
              rutFirmante: { type: string }
              resultado: { type: string, enum: [PARCIAL, COMPLETA] }
              grupoCompletado: { type: string, nullable: true }
              firmadoEn: { type: string, format: date-time }
        historial:
          type: array
          description: En orden cronológico
          items:
            type: object
            properties:
              estadoAnterior: { allOf: [{ $ref: '#/components/schemas/EstadoOperacion' }], nullable: true }
              estadoNuevo: { $ref: '#/components/schemas/EstadoOperacion' }
              evento: { type: string, enum: [REGISTRO, FIRMA, FIRMA_RECHAZADA, LIBERACION, CARGO_PROGRAMADO, RECHAZO_CORE, ANULACION, CADUCIDAD] }
              usuario: { allOf: [{ $ref: '#/components/schemas/UsuarioRef' }], nullable: true, description: null si lo generó un job }
              detalle: { type: string, nullable: true }
              ocurridoEn: { type: string, format: date-time }
```
En ms-operaciones los campos `usuario*` son solo `usuarioRegistroId`, `usuarioLiberacionId` y `usuarioId`; el BFF los reemplaza por `UsuarioRef`.

Código de error nuevo en la tabla del readme: `OPERACION_NO_ENCONTRADA` también como **404** (hoy solo "por operación"). `RANGO_INVALIDO` ya existe en `errores[]` para los catálogos.

## Plan de tests
| Criterio / regla | Nivel | Test | Resultado |
|---|---|---|---|
| Validación del filtro (rango, tamaño, página) | unit | `FiltroConsultaTest` | ✅ |
| RN-07 en el servicio (sin CONSULTAR → 403) | unit + integ | `ConsultarOperacionesUseCaseTest`, `ConsultaIT` | ✅ |
| E1 · solo la empresa activa, orden por número desc | integ | `ConsultaIT` | ✅ |
| E2 / E3 · filtros por estado y fechas (bordes incluidos) | integ | `ConsultaIT` | ✅ |
| E4 · rango inválido y parámetros mal formados | integ + bff | `ConsultaIT`, `bff/test/consulta.test.ts` | ✅ |
| Paginación (totales, página fuera de rango → contenido vacío) | integ | `ConsultaIT` | ✅ |
| E5 · detalle con firmas, grupo e historial ordenado | integ | `ConsultaIT` (operación firmada por Carla y Diego) | ✅ |
| E6 · otra empresa, inexistente o id no UUID → 404 | integ + bff | `ConsultaIT`, `consulta.test.ts` | ✅ |
| E8 · detalle de una liberada / rechazada por el core | integ | `ConsultaIT` | ✅ |
| Timeout de la base → 503 | integ | `ConsultaIT` (un `LOCK TABLE operacion IN ACCESS EXCLUSIVE MODE` desde otra conexión hace saltar el `statement_timeout` de 1 s) | ✅ |
| E9 · cargo PENDIENTE y EN_PROCESO en el detalle (también FIRMADA/EN_PROCESO por cargo inconsistente: "Intento de liberación", nunca "Liberada") | integ + unit | `ConsultaIT`, `detalle-operacion.spec.ts` | ✅ |
| E10 · RN-22: el GET no cambia `version` ni `actualizado_en` | integ | `ConsultaIT` | ✅ |
| Historial con dos eventos del mismo instante → REGISTRO primero, orden estable | integ | `ConsultaIT` | ✅ |
| Rutas: `/bandeja-firma` y `/bandeja-liberacion` no las captura `{id}`; id no UUID → 404 en el servicio | integ + bff | `ConsultaIT`, `consulta.test.ts` | ✅ |
| Aislamiento: otra empresa no aparece ni suma en el total; usuario con otra empresa activa (Elena en Pacífico) | integ | `ConsultaIT` | ✅ |
| `Location` en el registro | integ + bff | `RegistrarOperacionIT`, `operaciones.test.ts` | ✅ |
| D2 · usuarios de la empresa: incluye inactivos, solo `id`/`rut`/`nombre`; 401 sin token, 403 con token de servicio, con otra empresa o sin CONSULTAR | integ | `UsuariosControllerIT` y `UsuariosDeEmpresaUseCaseTest` (ms-usuarios; la regla vive en el caso de uso) | ✅ |
| BFF: autorización (401/403), validación del filtro, enriquecimiento con nombres, degradación si ms-usuarios falla, 503 | bff | `consulta.test.ts`, `usuariosClient.test.ts`, `operacionesClient.test.ts` | ✅ |
| Frontend: filtros en la query string (rango > 366 días descartado o con error en el formulario), Buscar siempre vuelve a consultar, tabla con cuentas completas, paginador, detalle, 404 (también al reintentar) | unit | `consulta-operaciones.spec.ts`, `detalle-operacion.spec.ts` | ✅ |
| E7 · menú sin "Consultar" | unit | `menu.spec.ts` (ya existe; se verifica) | ✅ |
| E2E: al final de la firma conjunta (Carla + Diego), Ana consulta, filtra por FIRMADA, busca la operación **por número** y abre el detalle | e2e | `frontend/e2e/firma.spec.ts` (se extiende: un spec nuevo que firme otra vez con Carla y Diego competiría por el mismo paso TOTP con los de firma y liberación) | ✅ |

## Tickets
1. TAV-BE-11a · ms-operaciones: dominio y casos de uso (`FiltroConsulta`, `Pagina`, `ConsultarOperacionesUseCase`) con puertos en memoria.
2. TAV-BE-11b · ms-operaciones: adaptador JDBC, `ConsultaController`, `Location` en el registro y OpenAPI.
3. TAV-BE-11c · ms-usuarios: `GET /empresas/{empresaId}/usuarios` (D2).
4. TAV-BFF-06 · Rutas, clientes, validación y enriquecimiento con nombres.
5. TAV-FE-06 · Listado con filtros y paginador; detalle con firmas e historial; enlace desde el registro.
6. TAV-QA-04 · E2E de la consulta (extensión de `firma.spec.ts`).
7. Readme: F5, §2.2, §4, errores, demo, estado y backlog.

## Dudas y supuestos
**Decisiones de Marco (puerta 1, 2026-12-15):**
1. **D1 · Fechas:** el rango filtra por fecha de curse (se puede dar solo desde o solo hasta). Sin filtro se listan todas, paginadas, la última registrada primero.
2. **D2 · Usuarios:** nombre y RUT, resueltos con el endpoint nuevo de ms-usuarios; si ms-usuarios no responde, el detalle se muestra igual sin nombres.
3. **D3 · Historial:** bitácora completa, con las firmas rechazadas (`FIRMA_RECHAZADA`).
4. **D4 · Cuentas:** *"no es necesario enmascarar"*. La consulta (listado y detalle) muestra la cuenta cargo y la cuenta abono completas. Corrige el "Cuentas enmascaradas" del issue. Los logs siguen enmascarando (regla de seguridad del CLAUDE.md) y las bandejas de firma y liberación no cambian.

**Dudas planteadas:**
- **D1 · Rango de fechas:** ¿el filtro es por **fecha de curse** o por fecha de registro? ¿Y sin filtro, qué se muestra? Propuesta: fecha de curse, y sin filtro todas las operaciones paginadas, de la más reciente a la más antigua.
- **D2 · Quién hizo cada paso:** la base de ms-operaciones solo guarda el id del usuario (y el RUT en las firmas). Propuesta: mostrar el **nombre y el RUT**, resueltos con un endpoint nuevo de ms-usuarios. Alternativa: solo el RUT (necesita una migración para guardar el RUT en el historial y en la liberación).
- **D3 · Firmas rechazadas:** ¿el historial del detalle muestra los eventos `FIRMA_RECHAZADA` (por ejemplo, "Elena · monto excedido")? Propuesta: sí, es la bitácora completa.
- **D4 · Cuentas en el detalle:** ¿el detalle muestra completa la cuenta abono del beneficiario, para verificarla, o enmascarada como en el listado? Propuesta: enmascaradas en todas partes, como dice el issue.

**Supuestos técnicos:**
- S1 · Paginación de 20 por página (máximo 50), por número descendente. El listado no limita el rango si no se pide uno; el límite de 366 días aplica solo con `desde` y `hasta`. Página fuera de rango → `contenido` vacío con los totales; 0 resultados → `totalPaginas` 0.
- S2 · Los parámetros desconocidos se ignoran; `estado` admite un solo valor. En el frontend, una query string manipulada vuelve a los valores por defecto.
- S6 · Un rechazo del core deja un solo evento (`RECHAZO_CORE`), como hoy: el detalle muestra quién intentó liberar a partir de `usuarioLiberacion` y `liberadaEn`, sin agregar un paso "Liberación".
- S7 · El listado muestra el estado de negocio; el estado de cargo y el motivo de rechazo van en el detalle.
- S8 · Los IT usan fixtures propios (las semillas solo existen en local/demo), con instantes distintos por evento.
- S3 · Un id que no es UUID se trata como inexistente (404), no como 400: no revela nada distinto.
- S4 · Fechas y horas del detalle con el offset de Chile.
- S5 · La cuenta cargo y la cuenta abono viajan completas en la API, como en las bandejas, y la consulta las muestra completas (D4). Los logs las enmascaran.
