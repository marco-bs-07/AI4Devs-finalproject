# HU-12b · Simulador de Firmas, Sociedades y Poderes (sim-firmas-poderes)
Issue: #7 · Rama: `hu-12b-sim-firmas-poderes` · Reglas: RN-09, RN-10, RN-12 · Depende de: TEC-01 (scaffold), HU-01 (JWT interno)

## Alcance
**Entra:**
- **sim-firmas-poderes:**
  - tablas `grupo_poder` y `grupo_miembro` (readme §3) y la semilla de grupos de poder (readme §1.4 y Gherkin de HU-04);
  - endpoints internos del readme §2.2: `POST /poderes/evaluar-firma` (**sin estado**, con el algoritmo de §2.2) y `GET /poderes/cuentas/{cuenta}`.
- **readme:**
  - el backlog marca HU-12b como hecha;
  - en §1.4, §2.2 y §3 se quitan las notas "llega con HU-12b";
  - §2.2 y §4 incluyen los contratos, con sus validaciones y errores.

**No entra:**
- La firma de operaciones (HU-04): el uso del simulador desde ms-operaciones, `FIRMA_DUPLICADA` (RN-11), el TOTP y el cambio de estado.
- El BFF y el frontend: ninguna ruta pública consume este simulador directamente.
- La administración de poderes: los grupos solo se cargan con datos semilla (readme §1.2.5).

## Criterios de aceptación
Los del issue #7 (casos del readme §2.6), más los marcados como *propuestos*.

```gherkin
Característica: Simulador de firmas y poderes

  Antecedentes:
    Dado que la cuenta "0011223344" tiene los grupos de poderes:
      | grupo            | tipo       | límite      | miembros      |
      | Gerencia General | INDIVIDUAL | 50.000.000  | Bruno         |
      | Directorio       | CONJUNTO   | 500.000.000 | Carla, Diego  |
      | Jefatura         | INDIVIDUAL | 5.000.000   | Elena         |

  Escenario: Firma individual que completa
    Cuando Bruno firma $10.000.000 sin firmantes previos
    Entonces el resultado es FIRMA_COMPLETA con el grupo "Gerencia General"

  Escenario: Monto excedido
    Cuando Elena firma $10.000.000
    Entonces el resultado es MONTO_EXCEDIDO con grupo null

  Escenario: Sin poderes
    Cuando Felipe firma cualquier monto en la cuenta "0011223344"
    Entonces el resultado es SIN_PODERES con grupo null

  Escenario: Firma conjunta en dos pasos
    Cuando Carla firma $120.000.000 sin firmantes previos
    Entonces el resultado es FIRMA_PARCIAL con el grupo pendiente "Directorio" (decisión 3)
    Cuando Diego firma $120.000.000 con Carla como firmante previo
    Entonces el resultado es FIRMA_COMPLETA con el grupo "Directorio"

  Escenario: Varios grupos completos: gana el de menor límite
    Dado que Bruno también es firmante previo
    Cuando Diego firma $10.000.000 con Carla y Bruno como firmantes previos
    Entonces el resultado es FIRMA_COMPLETA con el grupo "Gerencia General" (50M < 500M)

  Escenario: Lote mixto de HU-04, visto desde el simulador (propuesto)
    Cuando Carla firma $40.000.000 con Diego como firmante previo → FIRMA_COMPLETA "Directorio"
    Y Carla firma $120.000.000 sin firmantes previos → FIRMA_PARCIAL "Directorio"
    Y Carla firma $800.000.000 → MONTO_EXCEDIDO

  Escenario: Límite exacto (propuesto)
    Cuando Bruno firma exactamente $50.000.000 → FIRMA_COMPLETA "Gerencia General"
    Y Bruno firma $50.000.001 → MONTO_EXCEDIDO

  Escenario: Grupo no vigente (propuesto)
    Dado un grupo no vigente que incluye al firmante
    Entonces ese grupo no cuenta: ni para SIN_PODERES/MONTO_EXCEDIDO ni para completar

  Escenario: Cuenta sin grupos (propuesto)
    Cuando cualquiera firma en una cuenta sin grupos (p. ej. "9999999999")
    Entonces el resultado es SIN_PODERES (no 404: el simulador no conoce cuentas)

  Escenario: Validación de la solicitud (propuesto)
    Cuando falta la cuenta, el monto o el RUT, el monto no es un entero 1..999.999.999.999.999,
      un RUT no tiene el formato NNNNNNNN-D o falla el módulo 11, o firmantesPrevios trae más de 20
    Entonces 400 SOLICITUD_INVALIDA con {campo, codigo: OBLIGATORIO | VALOR_INVALIDO | LONGITUD_INVALIDA}
      (los elementos de la lista se informan como "firmantesPrevios[i]"; un JSON mal formado o un monto no entero
       da 400 SOLICITUD_INVALIDA sin errores[], como en el resto de los servicios)

  Escenario: Grupos de una cuenta (propuesto)
    Cuando se consulta GET /poderes/cuentas/0011223344
    Entonces se devuelven los 3 grupos (vigentes y no vigentes, con su marca), ordenados por límite y nombre,
      cada uno con sus miembros {rut, nombre} ordenados por el número del RUT
    Y una cuenta sin grupos responde 200 []

  Escenario: Seguridad (propuesto)
    Sin JWT interno, vencido o con firma inválida → 401 TOKEN_INTERNO_INVALIDO
    Con el token de servicio del BFF → 403 ACCESO_DENEGADO (ADR-0003, fail-closed)
```

## Diseño por capa
### sim-firmas-poderes (hexagonal, paquete `cl.bancoaustral.tav.simfirmaspoderes`)
- **domain** (sin Spring):
  - `Rut`: el mismo formato del sistema: cuerpo de 1 a 8 dígitos sin cero a la izquierda, sin puntos, con guion, DV `K` en mayúscula y módulo 11. Por ejemplo, Felipe es `9876543-3`. Se copia el de sim-core-cuentas, sin dependencia cruzada entre servicios. El contrato interno exige la `K` mayúscula; ms-operaciones normaliza el RUT antes de llamar (HU-04).
  - `TipoGrupo {INDIVIDUAL, CONJUNTO}`.
  - `GrupoPoder(id, cuenta, rutEmpresa, nombre, tipo, montoLimite long, vigente, miembros Set<Rut>)`. Invariantes: límite > 0, al menos un miembro y nombre no vacío. Métodos: `incluye(rut)`, `cubre(monto)` (límite ≥ monto) y `completoCon(firmantes)` (INDIVIDUAL: intersección no vacía; CONJUNTO: miembros ⊆ firmantes).
  - `ResultadoEvaluacion {SIN_PODERES, MONTO_EXCEDIDO, FIRMA_PARCIAL, FIRMA_COMPLETA}` y `Evaluacion(resultado, grupo nullable)`.
  - `EvaluadorFirma`: función pura con el **algoritmo del readme §2.2**, línea por línea. Recibe los grupos vigentes de la cuenta, el monto, el firmante y los previos. Si hay varios grupos completos, gana el de **menor límite**; si empatan en límite, el primero por nombre (desempate determinista).
  - **FIRMA_PARCIAL informa el grupo pendiente** (decisión 3): es el grupo del firmante que cubre el monto (`Gf` con límite ≥ monto, todos incompletos), con el mismo desempate. Siempre existe, porque si no hubiera ninguno el resultado sería MONTO_EXCEDIDO. Así la UI puede mostrar "faltan firmas del grupo Directorio", como en el wireframe de §1.3.
- **application:**
  - puerto `GrupoPoderRepositoryPort` con `buscarPorCuenta(cuenta)`;
  - `EvaluarFirmaUseCase`: carga los grupos de la cuenta y delega en `EvaluadorFirma`, que descarta los no vigentes. No guarda nada: es **sin estado**;
  - `ListarGruposUseCase`.
- **infrastructure:**
  - persistence: `GrupoPoderJpaEntity` con `@OneToMany` hacia `GrupoMiembroJpaEntity` (PK compuesta), ambos `@Immutable`, su repositorio (con `fetch join` de los miembros) y `GrupoPoderRepositoryAdapter`. El adaptador **descarta con WARN** los grupos que no cumplen las invariantes del dominio (sin miembros o con un RUT inválido), para que un dato corrupto no convierta en 500 la evaluación del resto de la cuenta;
  - web: `PoderesController` (`POST /poderes/evaluar-firma`, `GET /poderes/cuentas/{cuenta}`), los DTO `EvaluarFirmaRequest`, `EvaluacionResponse` y `GrupoResponse`, y la restricción `@RutValido` (módulo 11 como Bean Validation, para que todos los errores salgan en un único 400). No hace falta un manejador propio: los errores los mapea `ManejadorErroresComun` de `tav-comun`;
  - config: `CasosDeUsoConfig` y `ClockConfig` (ya existe; el simulador no usa la hora).
- **JSON estricto**, igual que en sim-core-cuentas: `allow-coercion-of-scalars=false` y `accept-float-as-int=false`. Así, un monto `"100"`, `1.5` o `1e6` responde 400. Un número fuera del rango de `long` responde 400, nunca 500. Los campos desconocidos (por ejemplo `rutEmpresa`) se ignoran, igual que en el core.
- **Comparaciones:** la cuenta se compara como texto, sin normalizar ceros (`11223344` ≠ `0011223344`). El desempate por nombre usa `String.compareTo`; los nombres de la semilla no tienen tildes.
- **`rut_empresa`** de `grupo_poder` es informativo: la evaluación filtra solo por cuenta, porque una cuenta pertenece a una sola empresa.
- **Flyway:**
  - `V2__grupos_de_poder.sql` crea las tablas de §3:
    - CHECK de `tipo` y de `monto_limite > 0`;
    - FK de miembro a grupo;
    - índice en `cuenta`.
  - La semilla va en `db/seed/V1000__semilla_poderes.sql`, solo para los perfiles local y demo. Los UUID son fijos.
- **Semilla** (ver duda 1):
  - Inversiones Los Robles SpA (`76123456-0`) tiene **los mismos 3 grupos en cada una de sus 4 cuentas** (`0011223344` a `0011223347`):
    - Gerencia General: INDIVIDUAL, $50.000.000, Bruno `13579246-2`;
    - Directorio: CONJUNTO, $500.000.000, Carla `15975346-8` y Diego `16482937-5`;
    - Jefatura: INDIVIDUAL, $5.000.000, Elena `18765432-7`.
  - Felipe (`9876543-3`) no está en ningún grupo.
  - Comercial Pacífico (`0022334455`) no tiene grupos: no tiene apoderados (Elena es delegada allí).
- **Seguridad:**
  - Todas las rutas exigen un JWT interno de usuario (`tav-comun`). El token de servicio responde 403, y no se agrega ninguna ruta a `rutas-token-servicio`.
  - El simulador representa un sistema externo: **no** valida funcionalidades, pertenencia ni que `rutFirmante` coincida con el usuario del JWT. Eso lo hace ms-operaciones en HU-04 (RN-07, RN-08).
- **Logs:** las cuentas se enmascaran (`****3344`). El RUT del firmante no es un secreto según el CLAUDE.md, pero solo se registra en DEBUG.

## Contratos
**Internos (sim-firmas-poderes)**

| Método y ruta | Request | Respuesta OK | Errores |
|---|---|---|---|
| `POST /poderes/evaluar-firma` | `{cuenta: string (1..20 dígitos), monto: entero 1..999.999.999.999.999, rutFirmante: "NNNNNNNN-D", firmantesPrevios: ["NNNNNNNN-D"] (0..20; opcional = [])}` | `200 {resultado: SIN_PODERES\|MONTO_EXCEDIDO\|FIRMA_PARCIAL\|FIRMA_COMPLETA, grupo: string\|null}`. `grupo` es un **nombre** de grupo: con FIRMA_COMPLETA, el que completó la firma (se guarda en `operaciones.firma.grupo_completado`); con FIRMA_PARCIAL, el grupo pendiente del firmante (decisión 3); null con SIN_PODERES y MONTO_EXCEDIDO | 400 `SOLICITUD_INVALIDA` (campos: `OBLIGATORIO`/`VALOR_INVALIDO`; más de 20 previos → `LONGITUD_INVALIDA`) · 401 · 403 |
| `GET /poderes/cuentas/{cuenta}` | `cuenta`: 1..20 dígitos | `200 [{nombre, tipo, montoLimite, vigente, miembros: [{rut, nombre}]}]`, ordenados por `montoLimite` y `nombre`; sin grupos → `[]` | 400 (cuenta no numérica) · 401 · 403 |

Los resultados de la evaluación van todos en un **200**: son respuestas válidas del sistema de poderes, igual que `SALDO_INSUFICIENTE` en el core. `rutFirmante` repetido dentro de `firmantesPrevios`, o previos duplicados entre sí, no son un error: el algoritmo usa la unión de conjuntos. La cota de 20 se cuenta sobre la lista tal como llega. Un elemento `null` en la lista responde 400; `firmantesPrevios: null` o ausente equivale a `[]`. La duplicidad (RN-11) la detecta ms-operaciones.

**Ejemplos (para los stubs de WireMock de HU-04):**
```json
POST /poderes/evaluar-firma
{"cuenta": "0011223344", "monto": 120000000, "rutFirmante": "16482937-5", "firmantesPrevios": ["15975346-8"]}
→ 200 {"resultado": "FIRMA_COMPLETA", "grupo": "Directorio"}

{"cuenta": "0011223344", "monto": 10000000, "rutFirmante": "18765432-7", "firmantesPrevios": []}
→ 200 {"resultado": "MONTO_EXCEDIDO", "grupo": null}

{"cuenta": "0011223344", "monto": 0, "rutFirmante": "18765432-7"}
→ 400 application/problem+json {"codigo": "SOLICITUD_INVALIDA", "errores": [{"campo": "monto", "codigo": "VALOR_INVALIDO"}], ...}
```

## Plan de tests
| Criterio / regla | Nivel | Test |
|---|---|---|
| T1 · `Rut`: válido, DV `K`; con puntos, sin guion, `k` minúscula o DV malo → inválido | unit | `RutTest` |
| T1b · `Rut`: cuerpo de 7 dígitos válido (`9876543-3`); cero a la izquierda → inválido | unit | `RutTest` |
| T2 · `GrupoPoder`: invariantes (límite ≤ 0, sin miembros, nombre vacío); `cubre` en el límite exacto y +1; `completoCon` INDIVIDUAL (uno basta) y CONJUNTO (todos, falta uno, previos ajenos) | unit | `GrupoPoderTest` |
| T3 · RN-09: Felipe → SIN_PODERES; cuenta sin grupos → SIN_PODERES; firmante solo en un grupo no vigente → SIN_PODERES | unit | `EvaluadorFirmaTest` |
| T4 · RN-10: Elena $10M → MONTO_EXCEDIDO; Bruno $50.000.001 → MONTO_EXCEDIDO; Carla $800M → MONTO_EXCEDIDO; un grupo no vigente de 500M **no** evita el MONTO_EXCEDIDO de uno vigente de 5M | unit | `EvaluadorFirmaTest` |
| T5 · RN-12: Bruno $10M → COMPLETA "Gerencia General"; Bruno $50M exacto → COMPLETA; Carla $120M → PARCIAL "Directorio" (grupo pendiente; con dos grupos pendientes, el de menor límite); Diego $120M con Carla previa → COMPLETA "Directorio"; Carla $40M con Diego previo → COMPLETA "Directorio" | unit | `EvaluadorFirmaTest` |
| T6 · Desempate: varios completos → el de menor límite (Diego $10M con Carla y Bruno → "Gerencia General"; entre individuales: Bruno $1M con Elena previa → "Jefatura"); empate de límite → por nombre | unit | `EvaluadorFirmaTest` |
| T7 · Casos límite del algoritmo: previos que no son miembros se ignoran; firmante repetido en previos; un grupo no vigente no completa aunque sus miembros hayan firmado; un firmante con un grupo que cubre y otro que no → evalúa con el que cubre; un grupo completado solo por los previos cuenta (`completaPorPreviosSinAporteDelFirmante`, ver supuestos); un grupo de otra cuenta no cuenta | unit | `EvaluadorFirmaTest` |
| T8 · Caso de uso: pasa al evaluador solo los grupos vigentes de la cuenta pedida | unit | `EvaluarFirmaUseCaseTest` |
| T9 · `POST /poderes/evaluar-firma` con PostgreSQL y la semilla: los 4 casos del issue, el desempate y Felipe; Bruno en `0022334455` → SIN_PODERES; `11223344` (sin ceros) → SIN_PODERES; evaluar N veces no cambia el número de filas de `grupo_poder` ni de `grupo_miembro` (sin estado) | integ | `PoderesControllerIT` |
| T10 · Validación 400: cada campo faltante; monto 0, negativo, decimal, `1e6`, texto, mayor al máximo o fuera de `long`; cuenta vacía, no numérica o de 21 dígitos; RUT con puntos, `k` minúscula o DV malo (firmante y previo); elemento `null` en previos; 21 previos (20 → OK); body vacío o no JSON. Límites válidos: monto 1 → 200; máximo → 200 MONTO_EXCEDIDO; previos ausentes o `null` → 200; campo desconocido → se ignora | integ | `PoderesControllerIT` |
| T11 · `GET /poderes/cuentas/{cuenta}`: los 3 grupos de 0011223344 ordenados, con sus miembros; 0022334455 → `[]`; cuenta no numérica o de 21 dígitos → 400 | integ | `PoderesControllerIT` |
| T12 · Semilla: los 3 grupos están en las 4 cuentas de Los Robles, ninguno en Pacífico, Felipe sin grupo y los nombres de los miembros como en §1.4; sin el perfil local/demo no hay semilla | integ | `SemillaPoderesIT` |
| T13 · Integridad de la BD: CHECK de tipo y de límite, y FK miembro → grupo | integ | `SemillaPoderesIT` |
| T14 · Seguridad en las 2 rutas: sin token, vencido o con firma inválida → 401; token de servicio → 403 | integ | `SeguridadPoderesIT` |
| T14b · Logs: la cuenta aparece enmascarada (`****3344`) y nunca completa | integ | `PoderesControllerIT` (`OutputCaptureExtension`) |
| T15 · Stack: `curl` al simulador dentro de compose con un JWT interno, en los casos del issue | manual | evidencia en el PR |

## Tickets
1. **TAV-BE-07a** · sim-firmas-poderes: dominio (`Rut`, `GrupoPoder`, `EvaluadorFirma`) y casos de uso, con sus tests unitarios.
2. **TAV-BE-07b** · sim-firmas-poderes: migración V2, semilla, adaptador JPA, controller, errores e IT.
3. **TAV-DOC** · readme:
   - backlog;
   - notas de §1.4, §2.2 y §3;
   - contratos de §2.2 (validaciones, `grupo` como nombre y grupo pendiente en PARCIAL, `[]`);
   - §4: descripción de `grupo` en `LoteFirmaResponse` (decisión 3);
   - §1.2.2 F3: la frase de los firmantes de grupos distintos (decisión 4);
   - §7: las entradas del PR del CI y de este PR se agregan **después del merge** (fase 7 de `implementar-hu`), cuando el número y el contenido ya son definitivos.

## Dudas y supuestos
**Decisiones de Marco (puerta 1, 2026-12-14):**
1. **Poderes en las 4 cuentas de Los Robles:** los mismos 3 grupos en `0011223344` a `0011223347`. HU-05 necesita operaciones FIRMADAS en las cuentas de saldo insuficiente, bloqueada y timeout.
2. **Comercial Pacífico sin grupos:** no tiene apoderados. Sus operaciones se registran, pero firmarlas da SIN_PODERES.
3. **FIRMA_PARCIAL informa el grupo pendiente** en `grupo`, para el texto del wireframe "faltan firmas del grupo Directorio". Cambia la descripción de `grupo` en §2.2 y §4.
4. **F3, "se pueden combinar firmantes de grupos distintos":** significa que las firmas acumuladas cuentan para completar cualquier grupo, pero un grupo solo se completa con sus propios miembros. Se reescribe la frase de F3 en el readme para que coincida con el algoritmo de §2.2.

**Supuestos técnicos:**
- `grupo` en la respuesta es el **nombre** del grupo, porque `operaciones.firma.grupo_completado` es `varchar(80)` y §4 lo define como string.
- Si varios grupos completos empatan en límite, gana el primero por nombre (el readme no define el desempate; con la semilla no ocurre).
- Una cuenta sin grupos responde SIN_PODERES y no 404: el simulador no conoce el catálogo de cuentas (vive en el core).
- Máximo de 20 `firmantesPrevios`: es una cota defensiva. Un grupo conjunto real no tiene más miembros.
- **Firma que completa sin aportar:** si los previos ya completaban un grupo, el simulador responde FIRMA_COMPLETA aunque el firmante actual no aporte, porque así lo dice el algoritmo. No se da en la práctica: una operación FIRMADA ya no está en la bandeja, y ms-operaciones rechaza firmarla por su estado (HU-04).
- El "100 % del algoritmo" del DoD de HU-04 se cubre con la tabla de casos de `EvaluadorFirmaTest` (todas las ramas del algoritmo). No se agrega un umbral de JaCoCo.
- `GET /poderes/cuentas/{cuenta}` incluye los grupos no vigentes con su marca `vigente`. Es una consulta de diagnóstico; la evaluación los ignora. En la semilla no hay grupos no vigentes: ese caso se prueba con datos propios del test.
