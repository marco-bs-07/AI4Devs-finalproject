# HU-03 · Registrar transferencia de alto valor
Issue: #5 · Rama: `hu-03-registro` · Reglas: RN-01 a RN-07, RN-22 · Depende de: HU-01 (sesión, JWT interno), HU-11 (feriados y bancos), HU-12a (cuentas del core)

## Alcance
**Entra:**
- **ms-operaciones:**
  - tablas `operacion` e `historial_estado` (readme §3);
  - `POST /operaciones` con los value objects `Rut`, `Monto` y `FechaCurse`;
  - validaciones contra ms-feriados (día hábil), ms-bancos (LBTR) y sim-core-cuentas (cuenta de la empresa);
  - evento `REGISTRO` en el historial.
- **tav-comun / BFF:** el JWT interno pasa a llevar el **RUT de la empresa activa** (`empresaRut`). ms-operaciones lo necesita para validar RN-02 y para guardar `rut_empresa`. Se actualiza ADR-0003.
- **BFF:** `POST /api/v1/operaciones` con `autorizar('REGISTRAR')` y validación zod.
- **Frontend:** pantalla `/registro` (TAV-FE-03), con validaciones en línea, selector de fecha con feriados y manejo de errores del backend.
- **E2E:** Ana registra una operación y ve "Operación N° … registrada".
- **readme:** §3 (nueva columna `banco_abono_nombre`), §4 (contrato y códigos) y §2.5 (claim `empresaRut`).

**No entra (recortes técnicos, a confirmar en la puerta 1):**
- Tablas `firma` y `shedlock`, y las semillas de operaciones en distintos estados (TAV-DB-01). Se crean en las HU que las usan (HU-04 y HU-05), para no dejar un esquema sin código que lo valide.
- `GET /api/v1/operaciones/{id}` y la consulta: son de HU-06, fuera de la entrega 2. Por eso **no se devuelve la cabecera `Location`** (apuntaría a una ruta inexistente). Se documenta como desviación en §4 hasta HU-06.
- El E2E termina en el mensaje de éxito, sin "verla en la consulta", por el mismo motivo. Se anota en el readme (TAV-FE-03).
- "Aparece en la bandeja de firma" (Gherkin del readme): la bandeja es de HU-04. Aquí se garantiza el dato del que depende (estado REGISTRADA y `empresa_id`).
- Las migraciones empiezan en V2, porque ya existe `V1__baseline.sql`. El índice de `estado_cargo` es parcial (`WHERE estado_cargo IN ('PENDIENTE','EN_PROCESO')`, como pide TAV-DB-01). El rol es `operaciones`, el que crea `db/init`.
- Idempotencia del POST (doble clic): el botón se deshabilita mientras hay un envío en curso. No hay clave de idempotencia en el servidor.

## Criterios de aceptación
Gherkin del readme §5 (HU-03), más los *propuestos*.

```gherkin
Característica: Registro de transferencia de alto valor

  Antecedentes:
    Dado que "Ana Delegada" inició sesión con la empresa activa "Inversiones Los Robles SpA" y la funcionalidad REGISTRAR

  Escenario: Registro exitoso
    Cuando completa cuenta cargo "0011223344", RUT beneficiario "76543210-3", nombre "Servicios Andes SpA",
      banco "Banco Cordillera" (102), cuenta abono "987654321", monto 120.000.000 y una fecha de curse hábil
    Y presiona "Registrar"
    Entonces la operación se crea en estado REGISTRADA, estado de cargo SIN_CARGO y un número correlativo (desde 1000)
    Y se muestra "Operación N° {numero} registrada" y el formulario se limpia
    Y el historial tiene el evento REGISTRO (null → REGISTRADA) con el usuario de Ana

  Escenario: RUT inválido
    Cuando ingresa el RUT beneficiario "76.543.210-9"
    Entonces se muestra "RUT inválido" junto al campo y "Registrar" queda deshabilitado
    Y si la petición llega al backend: 400 con errores [{rutBeneficiario, RUT_INVALIDO}]

  Escenario: Fecha no hábil
    Cuando elige un sábado o un feriado (por ejemplo, 2026-12-25)
    Entonces el selector no lo permite y, si se escribe a mano, se muestra "Debe seleccionar una fecha hábil"
    Y si la petición llega al backend: 400 FECHA_NO_HABIL

  Escenario: Fecha de hoy después del corte de las 16:00 (decisión 1)
    Dado que son las 16:00 o más (hora de Chile)
    Cuando registra con fecha de curse = hoy
    Entonces 422 CORTE_HORARIO y no se crea la operación
    Y el calendario del formulario empieza en el próximo día hábil
    Y a las 15:59:59 la fecha de hoy sí se acepta

  Escenario: Cuenta abono igual a la cuenta cargo (decisión 2)
    Cuando elige el banco 101 (Austral) y la cuenta abono "0011223344", igual a la cuenta cargo
    Entonces 422 CUENTA_ABONO_IGUAL_CARGO y no se crea la operación
    Pero con la cuenta abono "0011223345" (otra cuenta de la misma empresa en Austral) se registra

  Escenario: Duplicado permitido (decisión 3)
    Cuando registra dos veces la misma operación (mismos datos)
    Entonces se crean dos operaciones con números distintos

  Escenario: Fecha fuera de rango
    Cuando la fecha es anterior a hoy o posterior a hoy + 15
    Entonces no se puede seleccionar, y el backend responde 400 FECHA_FUERA_RANGO
    Y también si el calendario no cubre la fecha (CALENDARIO_NO_DISPONIBLE → FECHA_FUERA_RANGO)

  Escenario: Monto menor al mínimo
    Cuando ingresa el monto 0
    Entonces se muestra "El monto mínimo es $1", y el backend responde 400 MONTO_INVALIDO

  Escenario: El monto no se valida contra los poderes
    Cuando registra $5.000.000.000
    Entonces la operación queda REGISTRADA

  Escenario: Cuenta cargo ajena
    Cuando envía la cuenta "0022334455" (de Comercial Pacífico) estando en Los Robles
    Entonces 422 CUENTA_NO_PERTENECE y no se crea la operación

  Escenario: Banco que no participa en LBTR (propuesto)
    Cuando envía el banco 105 (Patagonia: sin LBTR), 106 (Andino: LBTR deshabilitado), 107 (Boreal: no vigente; GET /bancos/107 lo devuelve con vigente=false) o 999 (inexistente → 404)
    Entonces 422 BANCO_NO_PARTICIPA y no se crea la operación

  Escenario: Usuario sin funcionalidad
    Dado "Bruno Apoderado" (FIRMAR, CONSULTAR)
    Entonces no ve "Registrar" en el menú
    Y el BFF responde 403 SIN_FUNCIONALIDAD, y ms-operaciones también, si se le llama con su JWT

  Escenario: Servicio de catálogo caído (propuesto)
    Cuando ms-feriados, ms-bancos o sim-core-cuentas no responden
    Entonces 503 SERVICIO_NO_DISPONIBLE y no se crea la operación

  Escenario: La cuenta bloqueada se puede registrar (decisión 2 de HU-12a)
    Cuando registra con la cuenta 0011223346
    Entonces queda REGISTRADA (el bloqueo lo controla el core al liberar)
```

## Diseño por capa
### ms-operaciones (hexagonal, `cl.bancoaustral.tav.msoperaciones`)
- **domain:**
  - Value objects:
    - `Rut`: módulo 11 en formato `NNNNNNNN-D`; el BFF normaliza;
    - `Monto`: `long >= 1`, sin máximo (RN-03);
    - `FechaCurse.de(fecha, hoy)`: entre hoy y hoy + 15, si no `FechaFueraDeRangoException` (RN-04).
  - `Operacion` (agregado): fábrica `registrar(...)`, que crea el estado REGISTRADA y el cargo SIN_CARGO. No tiene métodos de edición (RN-22).
  - Enums `EstadoOperacion` y `EstadoCargo`; `EventoHistorial` como registro del historial.
  - Errores de dominio:
    - `CuentaNoPerteneceException`;
    - `BancoNoParticipaException`;
    - `FechaNoHabilException`;
    - `FechaFueraDeRangoException`;
    - `ServicioNoDisponibleException`, con el nombre del servicio.
- **application:**
  - `RegistrarOperacionUseCase`. Puertos de salida:
    - `OperacionRepositoryPort`;
    - `CalendarioPort.esHabil(fecha)`;
    - `BancosPort.consultar(codigo)` → `Optional<BancoLbtr>`;
    - `CuentasPort.cuentasDe(rutEmpresa)`.
  - Orden de las validaciones:
    1. Funcionalidad REGISTRAR (403).
    2. Formato y reglas locales (400): campos, RUT, monto y rango de fecha.
    2b. Reglas de negocio locales (422): `CORTE_HORARIO` (fecha = hoy desde las 16:00) y `CUENTA_ABONO_IGUAL_CARGO`.
    3. Día hábil (400).
    4. Banco LBTR (422).
    5. Cuenta de la empresa (422).
    6. Persistencia de la operación y del historial, en una transacción.
- **infrastructure:**
  - client:
    - `FeriadosRestAdapter` (`GET /dias-habiles/{fecha}`), `BancosRestAdapter` (`GET /bancos/{codigo}`) y `CuentasRestAdapter` (`GET /cuentas?rutTitular=`);
    - `RestClient` con connect de 1 s y read de 2 s;
    - **propagan el JWT de usuario** recibido y el `X-Correlation-Id`.
  - Mapeo de las respuestas de los servicios:
    - 404 del banco, `vigente=false` o LBTR deshabilitado → `BancoNoParticipa`;
    - 422 `CALENDARIO_NO_DISPONIBLE` → `FechaFueraDeRango`;
    - timeout, 5xx o 401/403 → `ServicioNoDisponible`.
  - persistence: `OperacionJpaEntity` (con `@Version`), `HistorialEstadoJpaEntity` y su adaptador.
  - web: `OperacionesController` (`POST /operaciones` → 201), DTOs y `ManejadorErroresOperaciones`.
- **Flyway:**
  - `V2__operacion.sql`: tabla con los CHECK de §3, `numero` con `GENERATED ALWAYS AS IDENTITY (START WITH 1000)` y los índices de §3. La columna nueva **`banco_abono_nombre varchar(120) NOT NULL`** guarda el nombre del banco al registrar (nota de HU-11).
  - `V3__historial_estado.sql`: tabla con FK e índice `(operacion_id, ocurrido_en)`.
- **Seguridad:**
  - El JWT de usuario es obligatorio. El token de servicio → 403 `ACCESO_DENEGADO`.
  - La funcionalidad REGISTRAR se valida de nuevo (RN-07) → 403 `SIN_FUNCIONALIDAD`.
  - Un contexto sin empresa activa (`empresaId` o `empresaRut` nulos) → 403 `ACCESO_DENEGADO`, nunca 500.
  - **Asignación masiva:** los campos que no son del request (`estado`, `numero`, `empresaId`, `usuarioRegistroId`) se ignoran; la empresa y el usuario salen siempre del JWT.
  - RN-22: no hay PUT, PATCH ni DELETE (405 en el servicio, 404 en el BFF).
- **Reglas de los campos (las mismas en el BFF y en el servicio):**
  - **RUT:** vacío → `OBLIGATORIO`; cualquier otro valor que no sea un RUT válido (sin DV, letras, DV malo) → `RUT_INVALIDO`. Se guarda en forma canónica `NNNNNNNN-D`, con `K` mayúscula.
  - **Nombre:** se recortan los espacios; si queda vacío → `OBLIGATORIO`; si tiene menos de 2 o más de 120 caracteres → `LONGITUD_INVALIDA`.
  - **Glosa:** opcional; `""` o solo espacios se guarda como null; más de 100 caracteres → `LONGITUD_INVALIDA`.
  - **Cuentas:** 1 a 20 dígitos (`VALOR_INVALIDO`).
  - **Banco:** exactamente 3 dígitos (`VALOR_INVALIDO`).
  - **Monto:** entero JSON, sin strings ni decimales. Menor que 1 o mayor que **999.999.999.999.999** → `MONTO_INVALIDO`. El máximo es el límite técnico de `numeric(15,0)` (§3); RN-03 no fija un máximo de negocio, y se documenta en §4.
  - **Fecha:** `yyyy-MM-dd` válida; si no, `VALOR_INVALIDO`.
- **Prioridad de los errores de fecha:** el rango se valida localmente antes que el día hábil. Una fecha fuera de rango devuelve solo `FECHA_FUERA_RANGO` y **no se llama a ms-feriados**.
- **Cuenta ajena e inexistente:** las dos responden el mismo `CUENTA_NO_PERTENECE` (no revela qué cuentas existen).
- **Atomicidad:** la operación y su historial se guardan en una sola transacción. Si falla el historial, no queda la operación.

### tav-comun y BFF: claim `empresaRut`
- `ContextoUsuario` agrega `empresaRut` (puede ser nulo, igual que `empresaId`, antes de fijar la empresa).
- El firmador del BFF lo toma de `sesion.empresaActiva.rut`.
- Se actualizan los tests de `JwtInterno` y los `BasePostgresIT` que construyen contextos.

### bff
- `POST /api/v1/operaciones`: `sesion` → `autorizar('REGISTRAR')` → **zod** (tipos y formatos de `RegistroOperacionRequest` en §4).
  - El RUT del beneficiario se acepta con o sin puntos y `k` minúscula, y se normaliza (`normalizarRut`) antes de reenviarlo.
  - Los errores de validación van a `errores[]` con códigos de campo.
- `operacionesClient.registrar(contexto, cuerpo)`: reenvía 400, 403 y 422 con `problemaReenviable`. Cualquier otro error, o un timeout, es 503.
- Respuesta: `201` con la `Operacion` (forma de §4, más `bancoAbonoNombre`).

### frontend (`features/registro`)
- **Ruta y formulario:** `/registro` con `funcionalidadGuard('REGISTRAR')`, que reemplaza a "En construcción". Formulario reactivo tipado con los campos y validaciones de TAV-FE-03.
- **Catálogos:** carga cuentas, bancos LBTR y feriados (con `hoy`, `desde` y `hasta` del BFF, en hora de Chile) mediante `toSignal`, con estado de carga visible.
- **Selector de fecha:** `mat-datepicker` con `min=fechaMinimaCurse` (decisión 1), `max=hasta` y un `dateFilter` que excluye fines de semana y feriados. Al escribir la fecha a mano se aplica `fechaHabilValidator` ("Debe seleccionar una fecha hábil").
- **Validadores y pipes:**
  - monto con formato de miles al mostrar y valor numérico entero; menor que 1 muestra "El monto mínimo es $1";
  - `RutPipe` para mostrar el RUT con puntos;
  - `rutValidator`, que ya existe.
- **Envío:**
  - botón deshabilitado si el formulario es inválido o hay un envío en curso;
  - un 201 muestra un snackbar "Operación N° {numero} registrada" y limpia el formulario;
  - un 400 asigna `errores[]` a los campos;
  - un 422, 403 o 503 muestra un mensaje global (`aria-live`);
  - un 401 lo resuelve el interceptor que ya existe.
- **Responsive:** sin scroll horizontal desde 360 px.

## Contratos
`POST /api/v1/operaciones` (BFF) ≡ `POST /operaciones` (ms-operaciones).

Request (readme §4, `RegistroOperacionRequest`):

```json
{ "cuentaCargo": "0011223344", "rutBeneficiario": "76543210-3", "nombreBeneficiario": "Servicios Andes SpA",
  "bancoAbonoCodigo": "102", "cuentaAbono": "987654321", "monto": 120000000, "fechaCurse": "2026-12-15",
  "glosa": "Pago proveedor" }
```

**201:**

```json
{ "id": "uuid", "numero": 1000, "cuentaCargo": "0011223344", "rutBeneficiario": "76543210-3",
  "nombreBeneficiario": "Servicios Andes SpA", "bancoAbonoCodigo": "102", "bancoAbonoNombre": "Banco Cordillera",
  "cuentaAbono": "987654321", "monto": 120000000, "fechaCurse": "2026-12-15", "glosa": "Pago proveedor",
  "estado": "REGISTRADA", "estadoCargo": "SIN_CARGO", "creadoEn": "2026-12-14T10:15:30-03:00" }
```

**Errores:**

| HTTP | `codigo` | Cuándo |
|---|---|---|
| 400 | `SOLICITUD_INVALIDA` | Uno o más campos inválidos. El detalle va en `errores[]`, con `OBLIGATORIO`, `VALOR_INVALIDO`, `LONGITUD_INVALIDA`, `RUT_INVALIDO`, `MONTO_INVALIDO`, `FECHA_FUERA_RANGO` o `FECHA_NO_HABIL`. Si hay **un solo error** con un código de negocio (`RUT_INVALIDO`, `MONTO_INVALIDO`, `FECHA_FUERA_RANGO` o `FECHA_NO_HABIL`), el `codigo` de primer nivel es ese código, como en el ejemplo de §4 |
| 401 | `NO_AUTENTICADO` | Sin sesión (BFF) |
| 403 | `SIN_FUNCIONALIDAD` | Sin REGISTRAR en la empresa activa (BFF y ms-operaciones) |
| 422 | `CORTE_HORARIO` | Fecha de curse = hoy, registrada desde las 16:00 (hora de Chile) |
| 422 | `CUENTA_ABONO_IGUAL_CARGO` | Banco 101 y cuenta abono igual a la cuenta cargo |
| 422 | `CUENTA_NO_PERTENECE` | La cuenta cargo no está entre las cuentas del RUT de la empresa activa |
| 422 | `BANCO_NO_PARTICIPA` | Banco inexistente, no vigente o sin LBTR habilitado |
| 503 | `SERVICIO_NO_DISPONIBLE` | ms-operaciones, ms-feriados, ms-bancos o sim-core-cuentas no responden |

## Plan de tests
| # | Criterio / regla | Nivel | Test |
|---|---|---|---|
| T1 | `Rut` (`k` → `K`, 7 dígitos, sin DV, letras); `Monto` (1, 0, −1, máximo y máximo+1); `FechaCurse` (hoy, hoy+15, hoy−1, hoy+16, cambio de año) con `Clock` fijo en Chile, incluido `2026-12-14T02:30Z` (hoy = 13 en Chile) y la hora de invierno (`creadoEn` con −04:00) | unit | `RutTest`, `MontoTest`, `FechaCurseTest` |
| T2 | `Operacion.registrar`: REGISTRADA, SIN_CARGO y sin edición. Corte: 15:59:59 con hoy → OK, 16:00:00 con hoy → `CORTE_HORARIO`, 16:00 con mañana → OK. Cuenta abono: 101 con la misma cuenta → error; 101 con otra cuenta → OK; 102 con el mismo número → OK | unit | `OperacionTest`, `FechaCurseTest` |
| T3 | Caso de uso: orden de validaciones; sin funcionalidad → 403 antes de llamar a nadie; fecha fuera de rango → no llama al calendario; feriados OK y bancos 503 → no llama a cuentas; cada rechazo **no persiste**; feliz → operación + historial con los datos del contexto | unit (puertos falsos) | `RegistrarOperacionUseCaseTest` |
| T4 | `POST /operaciones` contra PostgreSQL y servicios simulados con WireMock (contratos de §2.2): feliz (201, numero ≥ 1000, historial), 400 por campo, `FECHA_NO_HABIL`, `CALENDARIO_NO_DISPONIBLE` → `FECHA_FUERA_RANGO`, `BANCO_NO_PARTICIPA` (404, no vigente, sin LBTR), `CUENTA_NO_PERTENECE`, 503 por servicio, propagación del JWT de usuario y del correlation-id | integ | `RegistrarOperacionIT` |
| T4b | IT adicionales: cuenta bloqueada 0011223346 → 201; bancos 105, 106, 107 y 999; el 31-12 → `FECHA_NO_HABIL`; fecha `2026-02-30` y con hora → 400; monto string, decimal y máximo+1 → 400; bordes de nombre, glosa, cuentas y banco; JSON mal formado → 400; asignación masiva ignorada; Elena con Pacífico: `0022334455` → 201 y `0011223344` → `CUENTA_NO_PERTENECE` | integ | `RegistrarOperacionIT` |
| T5 | BD: monto 0 y estado fuera del catálogo fallan; 2 POST en paralelo → números distintos; si falla el historial, la operación no queda (atomicidad) | integ | `OperacionPersistenciaIT` |
| T6 | Seguridad: sin token → 401; token de servicio → 403 `ACCESO_DENEGADO`; sin REGISTRAR (Bruno, Elena en Los Robles) → 403 `SIN_FUNCIONALIDAD`; contexto sin empresa → 403; PUT/PATCH/DELETE → 405 | integ | `RegistrarOperacionIT` |
| T7 | tav-comun: `empresaRut` viaja en el JWT y llega al `ContextoUsuario` | unit | `JwtInternoTest` |
| T8b | BFF: `fechaMinimaCurse` en `/catalogos/feriados` (15:59 Chile → hoy, 16:00 → mañana, también en el cruce de año) | unit | `catalogos.test.ts` |
| T8 | BFF: sin sesión → 401; sin REGISTRAR → 403 sin llamar al servicio; zod (cada campo y sus bordes) → 400 `errores[]`; un error de negocio → `codigo` = ese error; varios errores → `SOLICITUD_INVALIDA` con los N errores; RUT con puntos y `k` se normaliza; campos extra se eliminan; el contexto lleva `empresaRut`; reenvío de 400/422/403; 503; PUT/DELETE → 404 | unit (supertest) | `operaciones.test.ts`, `operacionesClient.test.ts` |
| T9 | Frontend: `fechaHabilValidator`, `montoMinimoValidator`, `RutPipe`, formato de miles del monto; fecha enviada como `yyyy-MM-dd` sin desfase con `TZ=Pacific/Auckland` y `TZ=America/Los_Angeles` | unit | `*.spec.ts` |
| T10 | Componente: envío feliz (snackbar y limpieza; "120.000.000" → 120000000); monto 0 → "El monto mínimo es $1"; 400 con varios `errores[]` asignados a cada campo; 422 y 503 → mensaje global con `aria-live`; botón deshabilitado si es inválido o hay un envío en curso; filtro de fechas; cuenta bloqueada en el selector; si falla la carga de un catálogo, se muestra el error y no se puede enviar | componente (Testing Library) | `registro.spec.ts` |
| T10b | Menú y ruta: Bruno no ve "Registrar" y al ir a `/registro` se le redirige | unit FE | `layout.spec.ts`, `guards.spec.ts` (ya existen de HU-01; se verifica que cubren el caso) |
| T11 | E2E: Ana registra (cuenta 0011223344, Banco Cordillera, la **última** fecha hábil del rango, para no depender del corte horario) y ve "Operación N° … registrada"; sin scroll horizontal con un viewport de 360 px | e2e | `e2e/registro.spec.ts` |
| T12 | Stack: curl con Ana (feliz y cuenta ajena), Bruno (403) y Elena | manual | evidencia en el PR |

## Tickets
1. **TAV-COM-01:** `empresaRut` en el JWT interno (tav-comun y BFF), más ADR-0003.
2. **TAV-DB-01 (parcial):** V2 `operacion` y V3 `historial_estado`.
3. **TAV-BE-03:** dominio, caso de uso, adaptadores REST, controller y tests.
4. **TAV-BFF-03:** `POST /api/v1/operaciones`.
5. **TAV-FE-03:** pantalla de registro.
6. **TAV-QA-01:** E2E del registro.
7. **TAV-DOC:**
   - readme §2.5, §3 y §4 (RUT con puntos en el BFF, máximo del monto, sin `Location`);
   - Gherkin de §5 (numeración desde 1000);
   - TAV-FE-03 (E2E sin consulta, `fechaHabilValidator`);
   - §7 (PR #18);
   - checklist del issue #5 (`firma` y `shedlock` pasan a HU-04 y HU-05).

## Dudas y supuestos
**Decisiones de Marco (puerta 1, 2026-12-14):**
1. **Corte de las 16:00 en el registro:** a partir de las 16:00 (hora de Chile, 16:00:00 incluido), la fecha de curse debe ser el próximo día hábil o una posterior. Una fecha igual a hoy después del corte es un **error de negocio**: 422 `CORTE_HORARIO` con `errores [{fechaCurse, CORTE_HORARIO}]`. El rango sigue llegando a hoy + 15.
   - El frontend no lo calcula con el reloj del navegador. `GET /api/v1/catalogos/feriados` agrega `fechaMinimaCurse` (hoy antes de las 16:00 y mañana desde las 16:00; el filtro de días hábiles salta al próximo hábil). Es un cambio aditivo en el contrato de HU-11.
2. **Cuenta abono igual a la cuenta cargo:** no se permite. Con el banco 101 (Austral) y la misma cuenta → 422 `CUENTA_ABONO_IGUAL_CARGO` con `errores [{cuentaAbono, CUENTA_ABONO_IGUAL_CARGO}]`. Una transferencia entre dos cuentas **distintas** del mismo cliente en el mismo banco sí se permite. Se valida localmente, sin llamar a otros servicios.
3. **Duplicados:** se permiten sin aviso. El registro es el primer paso, y en la firma y la liberación el propio usuario controla la situación.

**Supuestos técnicos:**
- Las validaciones remotas (feriados, bancos y cuentas) se hacen **en secuencia**, en el orden del diseño. Si falla la primera, no se llama a las demás.
- `hoy` lo calcula ms-operaciones con su `Clock` en America/Santiago. El BFF no lo envía.
- El número de operación lo genera la BD (`IDENTITY`, desde 1000). Puede tener huecos si una transacción hace rollback, lo cual es aceptable.
- El nombre del beneficiario se guarda tal cual, sin espacios al inicio ni al final.
- La cuenta abono solo se valida como 1 a 20 dígitos (§4); no hay reglas por banco.
- Elena entra con **Comercial Pacífico** como empresa activa (HU-02 mínima: la primera por razón social).

**Ajustes tras la revisión adversarial:**
- Nombre y glosa con caracteres de control (`\p{Cc}`: NUL, tabulador, saltos de línea) → 400 `VALOR_INVALIDO`, validado en el frontend, el BFF y el servicio. La glosa es un campo de una línea.
- Plazo total del registro en ms-operaciones: 3 s (`tav.registro.presupuesto`). Si se supera, 503 `SERVICIO_NO_DISPONIBLE` y no se persiste nada. La transacción del registro fija `SET LOCAL statement_timeout` de 1 s (`tav.registro.timeout-sentencia`), sin afectar a Flyway ni a los jobs, y el pool espera conexión 2 s. Un timeout de sentencia, un lock que no se libera o la falta de conexión también dan 503. Peor caso hasta el commit: 3 + 2 + 3 × 1 = 8 s, menos que los 10 s del BFF.
- Si falla la recarga del calendario tras un `CORTE_HORARIO`, el campo fecha queda marcado con el error del servidor, pero el selector sigue ofreciendo hoy; si el usuario vuelve a elegirlo, recibe otro 422 (riesgo aceptado).
- El BFF normaliza los montos JSON equivalentes a entero (`120000000.0`, `1e3`), porque JSON no distingue entre esas formas.
- Tras un 422 `CORTE_HORARIO`, el frontend recarga el calendario (nueva `fechaMinimaCurse`) y marca el campo fecha.
