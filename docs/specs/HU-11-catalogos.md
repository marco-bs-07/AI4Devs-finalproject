# HU-11 · Catálogos de feriados y bancos
Issue: #3 · Rama: `hu-11-catalogos` · Reglas: RN-05, RN-06 · Depende de: TEC-01, HU-01 (sesión y JWT interno)

## Alcance
**Entra:**
- **ms-feriados:** tabla `feriado` con los feriados legales de Chile 2026–2027, la regla de día hábil (RN-05), `GET /feriados?desde=&hasta=` y `GET /dias-habiles/{fecha}`.
- **ms-bancos:** tablas `banco` y `banco_servicio`, semilla de bancos ficticios, `GET /bancos?servicio=` y `GET /bancos/{codigo}` (base de RN-06).
- **Caché Caffeine** en ambos servicios (readme §2.2): los catálogos cambian solo con una migración o una semilla.
- **BFF:** `GET /api/v1/catalogos/feriados` y `GET /api/v1/catalogos/bancos`, solo con sesión válida.
- readme §2.2, §3 y §4 actualizados con los contratos.

**No entra:**
- `GET /api/v1/catalogos/cuentas`. El issue lo lista en esta HU, pero depende de sim-core-cuentas, así que **se mueve a HU-12a** (#4), que crea ese servicio.
- La validación de RN-05 y RN-06 **al registrar**. Eso es de HU-03: ms-operaciones llamará a estos endpoints.
- Frontend: no hay pantalla nueva. El formulario de HU-03 consumirá los catálogos.
- Administración de catálogos: sin módulo de administración (readme §1.2.5); los datos vienen de las migraciones y la semilla.

## Criterios de aceptación
Del issue #3, más los marcados como *propuestos*.

```gherkin
Característica: Catálogos de feriados y bancos

  Escenario: Día feriado
    Cuando se consulta GET /dias-habiles/2026-09-18
    Entonces la respuesta es {fecha: "2026-09-18", habil: false, motivo: "FERIADO"}

  Escenario: Fin de semana
    Cuando se consulta GET /dias-habiles/2026-10-17 (sábado sin feriado)
    Entonces habil es false y motivo es "FIN_DE_SEMANA"

  Escenario: Día hábil
    Cuando se consulta GET /dias-habiles/2026-10-19 (lunes sin feriado)
    Entonces habil es true y motivo es null (la clave siempre está presente)

  Escenario: Feriados de un rango
    Cuando se consulta GET /feriados?desde=2026-09-01&hasta=2026-09-30
    Entonces se devuelven exactamente el 18 y el 19 de septiembre, ordenados por fecha

  Escenario: Rango que cruza el año (caso del datepicker de HU-03 a fin de año)
    Cuando se consulta GET /feriados?desde=2026-12-20&hasta=2027-01-04
    Entonces se devuelven exactamente 2026-12-25, 2026-12-31 (bancario) y 2027-01-01

  Escenario: Bancos LBTR
    Cuando se consulta GET /bancos?servicio=LBTR
    Entonces se devuelven exactamente, ordenados por nombre: Banco Austral, Banco Cordillera, Banco Litoral y Banco Valle Central
    Y no se devuelve Banco Patagonia Norte (solo TEF)

  Escenario: Catálogos solo con sesión
    Dado un usuario sin sesión
    Cuando consulta /api/v1/catalogos/feriados o /api/v1/catalogos/bancos
    Entonces recibe 401 NO_AUTENTICADO

  # --- propuestos ---
  Escenario: Banco deshabilitado solo para LBTR (decisión de Marco)
    Dado Banco Andino, vigente, habilitado en TEF y deshabilitado en LBTR
    Cuando se consulta GET /bancos?servicio=LBTR
    Entonces Banco Andino no aparece
    Y en GET /bancos?servicio=TEF sí aparece
    Y GET /bancos/106 lo devuelve con servicios [{LBTR, habilitado: false}, {TEF, habilitado: true}]

  Escenario: Banco no vigente
    Dado Banco Boreal, no vigente (habilitado en LBTR y TEF)
    Entonces no aparece en ningún servicio, y GET /bancos/107 lo devuelve con vigente=false

  Escenario: Banco inexistente
    Cuando se consulta GET /bancos/999
    Entonces la respuesta es 404 BANCO_NO_ENCONTRADO

  Escenario: Fecha fuera del calendario cargado
    Cuando se consulta GET /dias-habiles/2028-03-01 (año sin feriados cargados)
    Entonces la respuesta es 422 CALENDARIO_NO_DISPONIBLE
    # Se falla de forma segura: no se puede afirmar que un día es hábil sin conocer sus feriados.

  Escenario: Parámetros inválidos (siempre 400 SOLICITUD_INVALIDA con errores[] por campo)
    Falta desde o hasta                   → {campo, OBLIGATORIO}
    Fecha que no es ISO o no existe (2026-02-30) → {campo, VALOR_INVALIDO}
    desde > hasta, o hasta - desde > 365 días     → {hasta, RANGO_INVALIDO}
    servicio ausente → {servicio, OBLIGATORIO}; desconocido o en minúsculas → {servicio, VALOR_INVALIDO}
    codigo de banco que no son 3 dígitos  → {codigo, VALOR_INVALIDO}

  Escenario: El BFF informa "hoy" en hora de Chile
    Dado un usuario con sesión
    Cuando consulta GET /api/v1/catalogos/feriados sin parámetros
    Entonces recibe {hoy, desde: hoy, hasta: hoy + 15, feriados[]}, con hoy en America/Santiago
    # El datepicker de HU-03 usa este "hoy": no depende de la zona horaria del navegador

  Escenario: Los catálogos no exigen una funcionalidad concreta
    Dado Felipe, con sesión (solo FIRMAR y CONSULTAR)
    Cuando consulta los dos catálogos
    Entonces recibe 200
```

## Diseño por capa

### ms-feriados (hexagonal)
- **domain:**
  - `Feriado(fecha, descripcion, TipoFeriado, irrenunciable)`, `TipoFeriado {CIVIL, RELIGIOSO, BANCARIO}`.
    - `BANCARIO` es nuevo (decisión de Marco): el 31 de diciembre no es feriado legal, pero no hay LBTR. Para RN-05 cuenta como un feriado más. Cambia el CHECK de `feriado.tipo` en el readme §3, y RN-05 pasa a decir "no feriado legal **ni bancario**".
  - `DiaHabil(fecha, habil, Optional<MotivoNoHabil>)`, `MotivoNoHabil {FIN_DE_SEMANA, FERIADO}`.
  - `CalendarioHabil`: regla pura (RN-05). Si la fecha es feriado → `FERIADO`, **aunque además caiga en fin de semana** (es más informativo); si es sábado o domingo → `FIN_DE_SEMANA`; si no, hábil.
  - `RangoFechas(desde, hasta)`: value object con `desde ≤ hasta` y `hasta - desde ≤ 365` días (máximo 366 días contando ambos extremos).
- **application:**
  - `ConsultarFeriadosUseCase(rango)` y `ConsultarDiaHabilUseCase(fecha)`.
  - Puerto `FeriadoRepositoryPort { List<Feriado> entre(desde, hasta); Set<Integer> aniosCargados(); }`.
  - Si el año de la fecha, o **cualquiera** de los años del rango, no está cargado → `CalendarioNoDisponibleException` → 422 `CALENDARIO_NO_DISPONIBLE` (todo o nada: no se devuelven feriados parciales).
- **infrastructure:**
  - `FeriadoJpaEntity` y su repositorio, más un adaptador con `@Cacheable` (Caffeine, `maximumSize=100`, `expireAfterWrite=1h`).
    - La clave incluye los parámetros, solo se cachean los resultados correctos (las excepciones no) y las listas son inmutables (`List.copyOf`).
    - Un feriado nuevo (por ejemplo, una elección) se agrega con otra migración (V3…). Tras desplegarla, la caché puede tardar hasta 1 h en reflejarlo; en la práctica se reinicia el servicio. Queda documentado.
  - `FeriadosController` y `DiasHabilesController`, con DTOs como records.
- **Migración `V2__feriados.sql`:** tabla del readme §3 **y los datos 2026–2027 en la misma migración**. No van en `db/seed` porque son datos de referencia reales: sin ellos, con cualquier perfil, todos los días serían hábiles.

Feriados que se cargan. Se calcularon las fechas de Pascua y los traslados de las leyes 19.668 y 20.299, más el 17-09 por decisión de negocio; las fechas se verifican en un test.

| 2026 | 2027 | Descripción | Tipo | Irrenunciable |
|---|---|---|---|---|
| 01-01 | 01-01 | Año Nuevo | CIVIL | sí |
| 04-03 | 03-26 | Viernes Santo | RELIGIOSO | no |
| 04-04 | 03-27 | Sábado Santo | RELIGIOSO | no |
| 05-01 | 05-01 | Día Nacional del Trabajo | CIVIL | sí |
| 05-21 | 05-21 | Día de las Glorias Navales | CIVIL | no |
| 06-21 | 06-21 | Día Nacional de los Pueblos Indígenas | CIVIL | no |
| 06-29 | 06-28 (traslado) | San Pedro y San Pablo | RELIGIOSO | no |
| 07-16 | 07-16 | Virgen del Carmen | RELIGIOSO | no |
| 08-15 | 08-15 | Asunción de la Virgen | RELIGIOSO | no |
| 09-18 | 09-18 | Independencia Nacional | CIVIL | sí |
| 09-19 | 09-19 | Día de las Glorias del Ejército | CIVIL | sí |
| 10-12 | 10-11 (traslado) | Encuentro de Dos Mundos | CIVIL | no |
| 10-31 | 10-31 | Día de las Iglesias Evangélicas y Protestantes | RELIGIOSO | no |
| 11-01 | 11-01 | Día de Todos los Santos | RELIGIOSO | no |
| 12-08 | 12-08 | Inmaculada Concepción | RELIGIOSO | no |
| 12-25 | 12-25 | Navidad | RELIGIOSO | sí |
| 12-31 | 12-31 | Feriado bancario de fin de año | **BANCARIO** | no |

Se excluyen los feriados **regionales** (7 de junio en Arica y Parinacota, 20 de agosto en Chillán): LBTR es nacional. El **17 de septiembre** se agrega como feriado adicional de Fiestas Patrias en 2026 y 2027 (tipo CIVIL, no irrenunciable): lo pidió Marco al revisar el PR. No hay 20 de septiembre adicional. Tampoco hay elecciones nacionales en esos años.

### ms-bancos (hexagonal)
- **domain:** `Banco(codigo, nombre, rut, vigente, Map<Servicio, Boolean> habilitaciones)`, `Servicio {LBTR, TEF}`.
  - `Banco.operaEn(servicio)` = `vigente && habilitado(servicio)` (base de RN-06).
  - Dos niveles, por decisión de Marco: `banco.vigente` (el banco opera en general) y `banco_servicio.habilitado` (puede operar en ese servicio; por ejemplo, deshabilitado para LBTR, de alto valor, y habilitado para TEF, de bajo valor).
- **application:**
  - `ListarBancosUseCase(servicio)`: solo los que `operaEn(servicio)`, ordenados por nombre **en Java** (Collator es-CL, como ms-usuarios), sin depender de la collation de PostgreSQL. `servicios[]` siempre en orden `[LBTR, TEF]`.
  - `ConsultarBancoUseCase(codigo)`: devuelve el banco aunque no esté vigente; si no existe → 404 `BANCO_NO_ENCONTRADO`.
- **infrastructure:** `BancoJpaEntity` con `@ElementCollection` para `banco_servicio`, adaptador con caché Caffeine y `BancosController`.
- El RUT se guarda y se expone **normalizado sin puntos** (`97106000-K`), igual que en ms-usuarios; la tabla de abajo lo muestra con puntos solo para leerlo mejor. `codigo` es texto de 3 dígitos (`^[0-9]{3}$`), nunca número.
- **Migración `V2__bancos.sql`:** tablas del readme §3, más la columna nueva **`banco_servicio.habilitado boolean NOT NULL DEFAULT true`** (se actualiza el readme §3). **Semilla `db/seed/V1000__semilla_bancos.sql`** (bancos ficticios, perfiles local y demo):

| Código | Nombre | RUT | Vigente | Servicios |
|---|---|---|---|---|
| 101 | Banco Austral | 97.101.000-2 | sí | LBTR, TEF |
| 102 | Banco Cordillera | 97.102.000-8 | sí | LBTR, TEF |
| 103 | Banco Valle Central | 97.103.000-3 | sí | LBTR, TEF |
| 104 | Banco Litoral | 97.104.000-9 | sí | LBTR |
| 105 | Banco Patagonia Norte | 97.105.000-4 | sí | TEF |
| 106 | Banco Andino | 97.106.000-K | sí | TEF, LBTR (**deshabilitado**) |
| 107 | Banco Boreal | 97.107.000-5 | **no** | LBTR, TEF |

RUT ficticios con un DV válido según el módulo 11 (se verifica en un test). El código 102 coincide con el ejemplo del readme §4.

### tav-comun (corrección detectada en el análisis QA)
`ManejadorErroresComun` hoy responde **500** a `MissingServletRequestParameterException` y 400 **sin `errores[]`** a `MethodArgumentTypeMismatchException`. Se corrige en la librería, porque afecta a los 6 servicios:
- parámetro ausente → 400 `{campo: <nombre>, codigo: OBLIGATORIO}`;
- tipo o formato inválido (fecha, enum, path variable) → 400 `{campo: <nombre>, codigo: VALOR_INVALIDO}`.

Lleva tests en `ManejadorErroresComunTest`.

### BFF
- `clients/catalogosClient.ts`: `feriados(desde, hasta)` y `bancos(servicio)`, con un JWT interno **de usuario** (del contexto de la sesión), timeout y correlation-id, igual que `usuariosClient`. Los 400 y 422 se reenvían. Un **401 o 403** del servicio (por ejemplo, secretos distintos) → **503**, nunca reenviado: un 401 mandaría al usuario al login. Timeout o 5xx → 503.
- `routes/catalogos.ts`, montado con `requiereSesion`. No exige una funcionalidad concreta: son datos de referencia para cualquier usuario con sesión.
  - `GET /api/v1/catalogos/feriados?desde=&hasta=`. Los parámetros son **opcionales**: por defecto `[hoy, hoy+15]` (RN-04), con `hoy` calculado con el `Reloj` del BFF en America/Santiago. La validación del BFF es manual (sin zod: son dos parámetros de query) y comprueba que la fecha sea ISO y exista, y rechaza los parámetros repetidos (los arrays). El rango lo valida ms-feriados.
  - `GET /api/v1/catalogos/bancos?servicio=LBTR` (validación manual: `LBTR | TEF` en mayúsculas, **obligatorio** y sin repetirse).
  - Las respuestas llevan `Cache-Control: private, max-age=300`.
- docker-compose: el BFF recibe `MS_FERIADOS_URL` y `MS_BANCOS_URL` (ya las usa para la salud).

## Contratos

**Internos (readme §2.2)**

| Endpoint | 200 | Errores |
|---|---|---|
| `GET /feriados?desde=&hasta=` | `[{fecha, descripcion, tipo, irrenunciable}]` ordenados por fecha | 400 `SOLICITUD_INVALIDA` (`errores[]`: `OBLIGATORIO`, `VALOR_INVALIDO`, `RANGO_INVALIDO`) · 422 `CALENDARIO_NO_DISPONIBLE` |
| `GET /dias-habiles/{fecha}` | `{fecha, habil, motivo}` (`motivo` es `null` si es hábil) | 400 (fecha no ISO) · 422 `CALENDARIO_NO_DISPONIBLE` |
| `GET /bancos?servicio=` | `[{codigo, nombre, rut, vigente, servicios: [{servicio, habilitado}]}]`, solo los que operan en ese servicio | 400 (servicio ausente o desconocido) |
| `GET /bancos/{codigo}` | `{codigo, nombre, rut, vigente, servicios: [{servicio, habilitado}]}` | 404 `BANCO_NO_ENCONTRADO` |

Todos exigen un JWT interno **de usuario**; el token de servicio recibe 403, porque el filtro de tav-comun es *fail-closed*.

**BFF (readme §4)**

| Endpoint | 200 | Errores |
|---|---|---|
| `GET /api/v1/catalogos/feriados[?desde=&hasta=]` | `{hoy, desde, hasta, feriados: [{fecha, descripcion}]}` | 401 `NO_AUTENTICADO` · 400 · 422 `CALENDARIO_NO_DISPONIBLE` · 503 `SERVICIO_NO_DISPONIBLE` |
| `GET /api/v1/catalogos/bancos?servicio=LBTR` | `[{codigo, nombre}]` (array plano) | 401 · 400 · 503 |

El BFF reduce la respuesta a lo que usa la UI: el frontend no necesita ni el RUT del banco ni el tipo de feriado.

**Para HU-03** (queda anotado para sus stubs de WireMock):
- ms-operaciones **propaga el JWT de usuario** que recibe del BFF al consultar los catálogos; ningún job los necesita.
- Mapeo de errores:
  - 404 `BANCO_NO_ENCONTRADO`, `vigente=false`, o LBTR ausente o deshabilitado → 422 `BANCO_NO_PARTICIPA`;
  - `habil=false` → 400 `FECHA_NO_HABIL`;
  - 422 `CALENDARIO_NO_DISPONIBLE` → 400 `FECHA_FUERA_RANGO`;
  - ms-feriados o ms-bancos caídos → 503 `SERVICIO_NO_DISPONIBLE`.
- Para no depender del catálogo de vigentes al mostrar operaciones antiguas, HU-03 guarda el **nombre del banco** en la operación.

**Códigos nuevos:** `CALENDARIO_NO_DISPONIBLE` (422), `BANCO_NO_ENCONTRADO` (404) y `RANGO_INVALIDO` (código de campo en `errores[]`).

## Plan de tests
Los IT de ms-bancos activan el perfil `local` (la semilla de bancos solo se carga con `local` o `demo`). Las fechas esperadas de feriados salen de una **lista literal en el test, con la ley que las fija**, no del SQL.

| # | Criterio / regla | Nivel | Test |
|---|---|---|---|
| T1 | RN-05: feriado → FERIADO; feriado en sábado (2026-04-04, 2027-05-01) y en domingo (2026-06-21, 2027-09-19) → FERIADO; sábado y domingo sin feriado → FIN_DE_SEMANA; lunes y viernes normales → hábil; domingo de cambio de hora (2026-09-06) sin excepción | unit | `CalendarioHabilTest` |
| T2 | `RangoFechas`: desde > hasta; 365 días de diferencia (válido) y 366 (inválido); desde == hasta | unit | `RangoFechasTest` |
| T3 | Calendario: 2025-12-31 y 2028-01-01 → 422; 2026-01-01 → FERIADO; 2027-12-31 → FERIADO (bancario); 2027-12-30 → hábil; un rango 2025→2026 o 2027→2028 → 422 | unit + integ | `ConsultaCalendarioUseCaseTest`, `FeriadosControllerIT` |
| T4 | Migración: 17 feriados por año (16 legales + el 31-12 bancario), iguales a la lista literal del test (traslados 2027-06-28 y 2027-10-11 citando su ley) | integ | `FeriadosControllerIT` |
| T5 | `/feriados`: septiembre → exactamente [18, 19]; cruce de año → exactamente [2026-12-25, 2026-12-31, 2027-01-01]; desde == hasta feriado → 1; sin feriados → [] | integ | `FeriadosControllerIT` |
| T6 | `/dias-habiles`: los 3 escenarios del issue con JSONPath (`$.motivo` presente y null si es hábil); fecha serializada como `"2026-09-18"` | integ | `FeriadosControllerIT` |
| T7 | Errores por campo: falta desde/hasta → OBLIGATORIO; `2026-02-30`, `2026-9-18` y `18-09-2026` → VALOR_INVALIDO; rango → RANGO_INVALIDO | integ | `FeriadosControllerIT` |
| T8 | Manejador común: parámetro ausente → 400 OBLIGATORIO; tipo inválido → 400 VALOR_INVALIDO con su campo (antes, 500 y `errores: []`) | unit | `ManejadorErroresComunTest` (tav-comun) |
| T9 | Bancos: LBTR → exactamente [Austral, Cordillera, Litoral, Valle Central]; TEF → [Andino, Austral, Cordillera, Patagonia Norte, Valle Central]; `servicios` en orden [LBTR, TEF]; Andino aparece en TEF y no en LBTR; Boreal no aparece en ninguno; servicio ausente, `lbtr` o `XYZ` → 400 por campo | unit + integ | `BancoTest`, `ListarBancosUseCaseTest`, `BancosControllerIT` |
| T10 | `/bancos/106` → LBTR habilitado=false; `/bancos/107` → vigente=false; `/bancos/999` → 404 BANCO_NO_ENCONTRADO; `/bancos/0102` o `ABC` → 400 | integ | `BancosControllerIT` |
| T11 | Los RUT de la semilla son válidos con módulo 11 y están sin puntos | integ | `BancosControllerIT` |
| T12 | Seguridad en ambos servicios: sin token → 401 TOKEN_INTERNO_INVALIDO; token de servicio → 403 ACCESO_DENEGADO; `/actuator/health` sin token → 200 | integ | `FeriadosControllerIT`, `BancosControllerIT` |
| T13 | Caché: la segunda consulta igual no va a la BD; con otros parámetros (otro rango, TEF y LBTR) sí; un 422 no se cachea; la lista devuelta es inmutable. Sin `Thread.sleep` | integ | `FeriadosCacheIT`, `BancosCacheIT` |
| T14 | BFF sin sesión (sin cookie, expirada o manipulada) → 401 y **el cliente no se llama**, en los dos endpoints | BFF | `catalogos.test.ts` |
| T15 | BFF con sesión: forma reducida exacta (sin rut, vigente, servicios, tipo ni irrenunciable); el JWT recibido por el servicio es el **de usuario** (sub = usuarioId), no el de servicio; `Cache-Control` presente | BFF | `catalogos.test.ts`, `catalogosClient.test.ts` |
| T16 | BFF: feriados sin parámetros → `{hoy, desde, hasta}` = [hoy, hoy+15] en Santiago, con reloj fijo (incluido un instante a las 22:30 hora de Chile, cuando en UTC ya es el día siguiente) | BFF | `catalogos.test.ts` |
| T17 | BFF: la validación manual rechaza servicio ausente o en minúsculas, fechas inválidas y parámetros repetidos, **sin llamar** al servicio | BFF | `catalogos.test.ts` |
| T18 | BFF: 400 y 422 se reenvían; 401 o 403 del servicio → 503; 500 o timeout → 503 | BFF | `catalogosClient.test.ts` |
| T19 | Sin funcionalidad requerida: una sesión con solo CONSULTAR → 200 | BFF | `catalogos.test.ts` |
| T20 | Evidencia de punta a punta: curl con la sesión de Ana a los dos endpoints del BFF | manual | descripción del PR |

## Tickets
0. **tav-comun:** corrección del manejador de errores para los parámetros (T8).
1. **TAV-BE-08** · ms-feriados: dominio y casos de uso + tests → V2 con datos → adaptador, caché y controllers + IT.
2. **TAV-BE-09** · ms-bancos: dominio y casos de uso + tests → V2 + semilla → adaptador, caché y controller + IT.
3. **TAV-BFF-02** · BFF: `catalogosClient` + `routes/catalogos.ts` + tests; variables en compose.
4. Documentación: readme §2.2 (contratos), §3 (sin cambios de modelo; se anota que los feriados van en la migración), §4 (endpoints y códigos), §1.4 (bancos semilla con código y vigencia). El ticket `cuentas` se traslada al issue #4, y se actualizan los checklists de los issues #3 y #4 (en el issue, los feriados figuraban como semilla).

## Dudas y supuestos
**Decisiones de Marco (puerta 1, 2026-12-13):**
1. **31 de diciembre:** se trata como feriado → tipo `BANCARIO` (ver ms-feriados).
2. **Banco Austral:** se incluye como participante LBTR (código 101). Es una transferencia LBTR hacia el mismo banco.
3. **Banco deshabilitado:** dos flags. `banco.vigente` (general) y `banco_servicio.habilitado` por servicio: un banco puede operar TEF (bajo valor) y no LBTR (alto valor). Casos semilla: Andino (106), deshabilitado solo en LBTR, y Boreal (107), no vigente.
4. **Lista de feriados:** queda **pendiente de validación** por Marco. Si cambia algo antes del merge, se corrige en V2; después, con V3.

5. **Límite del calendario:** se cargan los feriados solo hasta 2027. Desde el 17-12-2027, el rango hoy..hoy+15 llega a 2028 → 422 `CALENDARIO_NO_DISPONIBLE`. Queda como limitación documentada en el readme.

**Spec aprobada por Marco el 2026-12-13** (puerta 1). La validación de la lista de feriados (punto 4) queda pendiente.

**Supuestos técnicos (salvo que digas lo contrario):**
- Los feriados van en la migración, no en la semilla: son datos reales de referencia.
- Un feriado que cae en fin de semana se informa como `FERIADO`.
- Un año sin calendario cargado → 422 (se falla de forma segura en vez de suponer que el día es hábil).
- `cuentas` pasa a HU-12a.
- Rango: máximo 366 días contando ambos extremos. Si alguno de sus años no está cargado → 422 completo.
- `servicio` se exige en mayúsculas (`lbtr` → 400).
- `irrenunciable` se guarda porque está en el modelo de §3, aunque ninguna regla lo use.
