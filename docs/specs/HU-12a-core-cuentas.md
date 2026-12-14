# HU-12a · Simulador del core de cuentas corrientes (sim-core-cuentas)
Issue: #4 · Rama: `hu-12a-core-cuentas` · Reglas: RN-02 (base), RN-18, RN-19 · Depende de: TEC-01, HU-01 (sesión y JWT interno), HU-11 (rutas de catálogos del BFF)

## Alcance
**Entra:**
- **sim-core-cuentas:**
  - tablas `cuenta` y `movimiento` (readme §3) y la semilla de cuentas del readme §1.4;
  - endpoints internos de readme §2.2: `GET /cuentas?rutTitular=`, `POST /cargos`, `GET /cargos/{idOperacion}` y `POST /cargos/{idOperacion}/reversa`;
  - escenarios forzados: saldo insuficiente (`0011223345`), cuenta bloqueada (`0011223346`) y timeout (`0011223347`).
- **BFF:** `GET /api/v1/catalogos/cuentas`, que devuelve las cuentas de la **empresa activa** de la sesión (ticket TAV-BFF-02b, que viene de HU-11).
- **readme:**
  - el backlog divide HU-12 en HU-12a (este core, entrega 2) y HU-12b (sim-firmas-poderes, entrega final);
  - §2.2, §3 y §4 con los contratos.

**No entra:**
- sim-firmas-poderes, que queda para HU-12b.
- El uso de los cargos y las reversas (liberación, HU-05) y la conciliación: esta HU solo deja listo el simulador.
- La validación de RN-02 al registrar. Es de HU-03: ms-operaciones comprobará que la cuenta cargo está entre las cuentas del titular.
- Frontend: no hay pantalla nueva. El selector de cuenta cargo de HU-03 consume el catálogo.

## Criterios de aceptación
Del issue #4, más los marcados como *propuestos*.

```gherkin
Característica: Simulador del core de cuentas

  Escenario: Cuentas de una empresa
    Cuando se consulta GET /cuentas?rutTitular=76123456-0
    Entonces se devuelven las 4 cuentas de Los Robles, ordenadas por número,
      con {numero, moneda, saldo, estado}

  Escenario: Titular sin cuentas (propuesto)
    Cuando se consulta GET /cuentas?rutTitular=11111111-1
    Entonces la respuesta es 200 []

  Escenario: RUT de titular inválido (propuesto)
    Cuando rutTitular falta, está vacío, trae puntos o no cumple el módulo 11
    Entonces 400 con {campo: "rutTitular", codigo: OBLIGATORIO | VALOR_INVALIDO}

  Escenario: Cargo exitoso
    Dado que la cuenta 0011223344 tiene saldo $2.000.000.000
    Cuando se hace POST /cargos {idOperacion: X, cuenta: "0011223344", monto: 120000000}
    Entonces el resultado es OK con saldoResultante 1.880.000.000
    Y queda un movimiento CARGO para X

  Escenario: Cargo idempotente
    Cuando se repite POST /cargos con el mismo idOperacion, cuenta y monto
    Entonces el resultado es OK con el saldoResultante guardado en el movimiento original
      (no el saldo actual: si entre medio hubo otro cargo, la repetición devuelve el valor original)
    Y el saldo no se descuenta dos veces

  Escenario: Cargo de una operación ya reversada (propuesto)
    Cuando se repite POST /cargos con un idOperacion cuyo cargo ya fue reversado
    Entonces 409 CARGO_REVERSADO y el saldo no cambia (un idOperacion se carga una sola vez)

  Escenario: Mismo idOperacion con otros datos (propuesto)
    Cuando se repite el idOperacion X con otra cuenta u otro monto
    Entonces 409 CARGO_INCONSISTENTE y el saldo no cambia

  Escenario: Saldo insuficiente
    Cuando se carga $10.000.000 a 0011223345 (saldo $1.000.000)
    Entonces el resultado es SALDO_INSUFICIENTE, sin movimiento y sin cambio de saldo

  Escenario: Cuenta bloqueada
    Cuando se carga cualquier monto a 0011223346
    Entonces el resultado es CUENTA_BLOQUEADA, sin movimiento

  Escenario: Timeout
    Cuando se carga cualquier monto a 0011223347
    Entonces el simulador no responde antes del timeout del cliente (3 s, readme §2.1)
    Y cuando por fin responde, es 504 TIEMPO_EXCEDIDO y no aplicó el cargo (ver duda 1)
    Y las validaciones (400), la cuenta inexistente (404) y la repetición inconsistente (409) responden sin esperar
    Y la reversa sobre 0011223347 responde de inmediato

  Escenario: Cuenta inexistente (propuesto)
    Cuando se carga a la cuenta 9999999999
    Entonces 404 CUENTA_NO_ENCONTRADA

  Escenario: Consulta del cargo (para la conciliación)
    Cuando se consulta GET /cargos/X después de un cargo OK
    Entonces 200 {idOperacion, cuenta, monto, estado: APLICADO, aplicadoEn}
    Y después de la reversa, estado es REVERSADO
    Y si no hubo cargo (nunca llegó o fue rechazado), 404 CARGO_NO_ENCONTRADO

  Escenario: Reversa
    Cuando se hace POST /cargos/X/reversa después de un cargo OK
    Entonces el resultado es REVERSADA y el saldo vuelve al valor anterior
    Y repetir la reversa devuelve REVERSADA sin devolver el monto dos veces

  Escenario: Reversa sin cargo previo
    Cuando se hace POST /cargos/Y/reversa sin un cargo de Y
    Entonces el resultado es NO_APLICA con saldoResultante null

  Escenario: Catálogo de cuentas en el BFF
    Dado que Ana inició sesión con la empresa activa Los Robles
    Cuando pide GET /api/v1/catalogos/cuentas
    Entonces recibe las 4 cuentas de Los Robles como [{numero, moneda}] (sin parámetros: el RUT sale de la sesión)
    Y la lista incluye la cuenta bloqueada 0011223346, sin indicar su estado (decisión 2)
    Y no incluye saldos (decisión 3)
    Y Elena, con la empresa activa Comercial Pacífico, recibe solo 0022334455
    Y Elena, con la empresa activa Los Robles, recibe las 4 de Los Robles
    Y sin sesión recibe 401
```

## Diseño por capa
### sim-core-cuentas (hexagonal, paquete `cl.bancoaustral.tav.simcorecuentas`)
- **domain:**
  - `Rut`: formato `NNNNNNNN-D`, **sin puntos y con guion**, igual que en el resto del sistema (decisión 5). DV `K` en mayúscula, módulo 11. Es el mismo algoritmo que ms-usuarios, sin dependencia cruzada;
  - `EstadoCuenta {ACTIVA, BLOQUEADA}`;
  - `Cuenta(numero, rutTitular, moneda, saldo long, estado, simularTimeout)`, con `evaluarCargo(monto)` → `ResultadoCargo {OK, SALDO_INSUFICIENTE, CUENTA_BLOQUEADA}`. El bloqueo se evalúa antes que el saldo. `cargar(monto)` y `abonar(monto)` mantienen `saldo >= 0`;
  - `TipoMovimiento {CARGO, REVERSA}`, `Movimiento`;
  - `ResultadoReversa {REVERSADA, NO_APLICA}`;
  - excepciones `CuentaNoEncontradaException`, `CargoNoEncontradoException` y `CargoInconsistenteException`.
- **application:**
  - puertos `CuentaRepositoryPort` (incluye `bloquearParaActualizar(numero)`), `MovimientoRepositoryPort` y `SimuladorTimeoutPort` (espera simulada, inyectable: en los tests unitarios no espera);
  - casos de uso `ListarCuentasUseCase`, `CargarUseCase`, `ConsultarCargoUseCase` y `ReversarCargoUseCase`. Cargo y reversa son `@Transactional`.
- **Concurrencia:**
  - cargo y reversa toman la cuenta con `SELECT … FOR UPDATE` (`PESSIMISTIC_WRITE`), así que los movimientos de una misma cuenta se serializan. `@Version` se mantiene como red de seguridad;
  - `UNIQUE (id_operacion, tipo)` garantiza la idempotencia aunque lleguen dos cargos iguales a la vez: si el segundo choca con la restricción, se relee y se responde como repetición.
- **Orden de las comprobaciones del cargo:**
  1. Bean Validation (400).
  2. La cuenta existe (404).
  3. ¿Ya hay un movimiento para el idOperacion? Una repetición idéntica devuelve el resultado guardado; con otra cuenta u otro monto, 409 `CARGO_INCONSISTENTE`; si el cargo ya fue reversado, 409 `CARGO_REVERSADO`.
  4. Si la cuenta simula el timeout, espera.
  5. Bloqueo de la fila, nueva comprobación de la repetición (ahora con el bloqueo tomado), evaluación del cargo y registro del movimiento.
- **Concurrencia con la misma operación:** dos cargos del mismo idOperacion sobre la misma cuenta se serializan con el bloqueo de la fila; el segundo encuentra el movimiento y responde como repetición (200 OK con el mismo saldo).
  - Si son de **cuentas distintas**, pueden chocar con el `UNIQUE`. En PostgreSQL eso aborta la transacción, así que el controlador captura `DataIntegrityViolationException` **fuera** de ella y reevalúa en una transacción nueva → 409 (nunca 500).
- **JSON estricto:** `spring.jackson.mapper.allow-coercion-of-scalars=false` y `deserialization.accept-float-as-int=false`. `"100"` y `1.5` como monto → 400. Monto máximo `999.999.999.999.999` (cabe en `numeric(15,0)`), y por encima → 400 `VALOR_INVALIDO`. La cuenta se compara tal cual, sin normalizar ceros a la izquierda.
- **Estado del cargo:** se deriva de los movimientos. APLICADO si solo hay CARGO, REVERSADO si también hay REVERSA. `aplicadoEn` y `reversadoEn` salen de `movimiento.creado_en`, así que no se agregan columnas a §3.
- **Timeout:** si la cuenta tiene `simular_timeout`, el cargo espera `tav.core.retardo-timeout` (5 s por defecto, más que los 3 s del cliente) y después responde `504 TIEMPO_EXCEDIDO` **sin aplicar el cargo**. La espera ocurre **antes** de abrir la transacción, para no retener el bloqueo de la fila.
- **infrastructure:**
  - persistence: `CuentaJpaEntity`, `MovimientoJpaEntity`, repositorios y adaptadores;
  - web: `CuentasController`, `CargosController`, DTOs y `ManejadorErroresCore`;
  - config: `CasosDeUsoConfig`, `ClockConfig` (ya existe) y `SimuladorTimeoutAdapter`.
- **Flyway:** `V2__cuentas_y_movimientos.sql` crea las tablas con sus CHECK, `UNIQUE (id_operacion, tipo)` y el índice `rut_titular`. La semilla va en `db/seed/V1000__semilla_cuentas.sql`, solo para los perfiles local y demo.
- **Seguridad:**
  - Todas las rutas exigen un JWT interno de usuario: sin token, vencido o con firma inválida → 401 `TOKEN_INTERNO_INVALIDO`.
  - El token de servicio no vale: es fail-closed, responde 403 `ACCESO_DENEGADO` (ADR-0003) y no se agrega ninguna ruta a la lista.
  - **Deuda para HU-05/HU-09:** los jobs (cargo programado a las 08:00 y conciliación) no tienen usuario. Cuando lleguen, se agregará su ruta a `rutas-token-servicio` con un ADR.
  - El simulador representa un sistema externo, así que **no** valida funcionalidades ni pertenencia. RN-02 y las funcionalidades se validan en el BFF y en ms-operaciones.
- **Logs:** las cuentas se enmascaran (`****3344`).

### bff
- **Ruta:** `GET /api/v1/catalogos/cuentas`, dentro del router de catálogos (sesión obligatoria y sin parámetros). Llama a `GET /cuentas?rutTitular=<empresaActiva.rut>` con el JWT interno del usuario.
- **Respuesta:** `200 [{numero, moneda}]`. **Sin saldo ni estado:** el saldo solo se ve al liberar (HU-05), y el bloqueo lo controla el core al cargar (decisiones 2 y 3). Usa `Cache-Control: private, no-cache`: la lista depende de la **empresa activa** de la sesión, y si se cacheara en el navegador, un futuro cambio de empresa mostraría las cuentas de la anterior.
- **Cliente:** `catalogosClient.cuentas(rutTitular, contexto)`. Cualquier error del core da **503**, incluidos 400 y 404: el usuario no envió parámetros, así que un 400 sería un fallo interno. Lo mismo vale para una caída, un timeout o un cuerpo que no es JSON.
- **Configuración:** `SIM_CORE_CUENTAS_URL` (por defecto `http://sim-core-cuentas:8086`), también en la sonda de salud.

## Contratos
**Internos (sim-core-cuentas)**

| Método y ruta | Request | Respuesta OK | Errores |
|---|---|---|---|
| `GET /cuentas?rutTitular=` | RUT `NNNNNNNN-D` (sin puntos, con guion) | `200 [{numero, moneda, saldo, estado}]`, ordenadas por número | 400 `rutTitular` `OBLIGATORIO`/`VALOR_INVALIDO` · 401 |
| `POST /cargos` | `{idOperacion: uuid, cuenta: string(1..20 dígitos), monto: entero 1..999.999.999.999.999}` | `200 {idOperacion, resultado: OK\|SALDO_INSUFICIENTE\|CUENTA_BLOQUEADA, saldoResultante}` (`saldoResultante` es null salvo con OK) | 400 (campos) · 404 `CUENTA_NO_ENCONTRADA` · 409 `CARGO_INCONSISTENTE` / `CARGO_REVERSADO` · 504 `TIEMPO_EXCEDIDO` (escenario forzado) · 401 |
| `GET /cargos/{idOperacion}` | — | `200 {idOperacion, cuenta, monto, estado: APLICADO\|REVERSADO, aplicadoEn, reversadoEn}` | 400 (`idOperacion` no es UUID) · 404 `CARGO_NO_ENCONTRADO` · 401 · 403 |
| `POST /cargos/{idOperacion}/reversa` | sin cuerpo | `200 {idOperacion, resultado: REVERSADA\|NO_APLICA, saldoResultante}` (`saldoResultante` es null con NO_APLICA; la repetición devuelve el valor guardado) | 400 · 401 · 403 |

Los resultados de negocio del cargo (`SALDO_INSUFICIENTE`, `CUENTA_BLOQUEADA`) van en un **200**: son respuestas válidas del core, no errores HTTP. Así lo dice readme §2.2 ("devuelve OK | SALDO_INSUFICIENTE | CUENTA_BLOQUEADA").

**BFF**

| Método y ruta | Respuesta OK | Errores |
|---|---|---|
| `GET /api/v1/catalogos/cuentas` | `200 [{numero, moneda}]` | 401 `NO_AUTENTICADO` · 503 |

## Plan de tests
| Criterio / regla | Nivel | Test |
|---|---|---|
| T1 · `Rut` válido o inválido (DV, módulo 11) | unit | `RutTest` |
| T1b · `Rut`: DV `K` válido; con puntos, sin guion o con `k` minúscula → inválido | unit | `RutTest` |
| T2 · `evaluarCargo`: OK; saldo justo (monto = saldo → OK, queda en 0); +1 → insuficiente; saldo 0 y monto 1 → insuficiente; bloqueada antes que el saldo | unit | `CuentaTest` |
| T3 · Cargo: OK; idempotente con el saldo **guardado** (cargo X, cargo Y, repetir X → saldo original de X); inconsistente; reversado → 409; insuficiente y bloqueada sin movimiento | unit | `CargarUseCaseTest` (puertos en memoria) |
| T4 · Timeout: espera y no aplica el cargo. Sin dormir en el test. Las validaciones, el 404 y el 409 no llaman a la espera | unit | `CargarUseCaseTest` con un `SimuladorTimeoutPort` falso que cuenta las llamadas |
| T5 · Reversa: REVERSADA, idempotente y NO_APLICA | unit | `ReversarCargoUseCaseTest` |
| T6 · `GET /cuentas`: Los Robles (4, ordenadas), Pacífico (1), sin cuentas, 400 (falta, vacío, con puntos `76.123.456-0`, sin guion, DV malo, repetido) | integ | `CuentasControllerIT` |
| T6b · Semilla: 5 cuentas con sus estados y saldos; `simular_timeout` solo en 0011223347 | integ | `CuentasControllerIT` |
| T7 · Cargo de punta a punta con PostgreSQL: saldo, movimiento e idempotencia (el segundo POST no crea fila) | integ | `CargosControllerIT` |
| T8 · 0011223345 → SALDO_INSUFICIENTE; 0011223346 → CUENTA_BLOQUEADA; 9999999999 y `11223344` (sin ceros) → 404; 409 inconsistente y reversado; 400 de validación (monto 0, negativo, decimal, texto o mayor al máximo; cuenta vacía, no numérica o de 21 dígitos; idOperacion no UUID; campos faltantes) | integ | `CargosControllerIT` |
| T9 · Timeout real con `retardo-timeout=300ms`: un cliente con read timeout de 100 ms falla. Después, una segunda llamada **sin** timeout recibe 504 `TIEMPO_EXCEDIDO`, y recién entonces se comprueba que el saldo no cambió y que no hay movimiento. La reversa sobre 0011223347 responde en menos de 300 ms | integ | `CargosTimeoutIT` |
| T10 · Consulta del cargo: APLICADO → REVERSADO; 404 si fue rechazado o no existe | integ | `CargosControllerIT` |
| T11 · Reversa con BD: saldo restituido, idempotente (el mismo `saldoResultante`), NO_APLICA con `saldoResultante` null; después, `GET /cargos/X` trae `reversadoEn` | integ | `CargosControllerIT` |
| T12 · Concurrencia: 2 cargos simultáneos del mismo idOperacion → los dos 200 OK con el mismo saldo y un solo movimiento; mismo idOperacion en cuentas distintas → uno OK y el otro 409 (nunca 500); N cargos distintos sobre una cuenta → saldo exacto; 2 reversas simultáneas → un solo REVERSA | integ | `CargosConcurrenciaIT` |
| T13 · Seguridad en las 4 rutas: sin token, vencido o con firma inválida → 401; token de servicio → 403 `ACCESO_DENEGADO` | integ | `SeguridadCoreIT` |
| T14 · BFF: sin sesión → 401; con sesión usa `empresaActiva.rut` (Ana → Los Robles; Elena con Pacífico → 1 cuenta; Elena con Los Robles → 4); `Cache-Control: private, no-cache`; ignora los parámetros de query; la respuesta no trae `saldo` ni `estado` aunque el core los envíe | unit (supertest) | `catalogos.test.ts` |
| T15 · BFF cliente: JWT del usuario, RUT codificado en la query; 400, 404, 5xx, timeout o no JSON → 503 | unit | `catalogosClient.test.ts` |
| T16 · Stack: curl con la sesión de Ana y con la de Elena | manual/e2e | evidencia en el PR |

Las cuentas en los logs se verifican a ojo en la revisión. No hay test automático para eso.

## Tickets
1. **TAV-BE-06a** · sim-core-cuentas: dominio (`Rut`, `Cuenta`, `Movimiento`) y casos de uso con sus tests unitarios.
2. **TAV-BE-06b** · sim-core-cuentas: migración V2, semilla, adaptadores JPA, controllers, errores e IT.
3. **TAV-BFF-02b** · BFF: `GET /api/v1/catalogos/cuentas`, cliente, configuración y tests.
4. **TAV-DOC** · readme:
   - backlog HU-12a/12b;
   - §1.4: saldos de las cuentas bloqueada y de timeout;
   - §2.2: el timeout responde 504 después de la demora y sin aplicar el cargo;
   - §3: el estado se deriva de los movimientos;
   - §4: los códigos `CUENTA_NO_ENCONTRADA`, `CARGO_INCONSISTENTE`, `CARGO_REVERSADO`, `CARGO_NO_ENCONTRADO` y `TIEMPO_EXCEDIDO`;
   - §7: las entradas de los PR #16 y #17.

## Dudas y supuestos
**Decisiones de Marco (puerta 1, 2026-12-13):**
1. **Timeout:** si el servicio no responde, el cargo **no** se aplica.
2. **Cuenta bloqueada:** el caso real es una cuenta activa al registrar que se bloquea antes de liberar. Quien valida el bloqueo es el **core, al cargar**. Por eso el catálogo de registro no filtra por estado ni lo muestra, y el registro no valida el estado. En la semilla, 0011223346 ya está bloqueada y representa ese bloqueo posterior.
3. **Saldo:** solo se muestra al **liberar** (HU-05). Ni el registro ni la firma lo usan, así que el catálogo del BFF no lo expone. El endpoint interno `GET /cuentas` sí lo trae, para HU-05. Al no exponer saldos, el catálogo sigue la regla de los demás (basta la sesión).
   - Hay que corregir el readme en TAV-FE-03: el selector muestra el número, no el saldo.
4. **Reversa:** siempre se permite si hubo cargo, sin mirar el estado actual de la cuenta.
5. **RUT:** se mantiene el formato actual del sistema: sin puntos y con guion (`76123456-0`).

**Supuestos técnicos:**
- Saldos de la semilla que el readme no fija: `0011223346` (bloqueada) y `0011223347` (timeout) con $500.000.000 cada una. Así, sus escenarios fallan por bloqueo o timeout y nunca por saldo.
- Un cargo rechazado (saldo o bloqueo) no deja registro: repetirlo vuelve a evaluar la cuenta. No hay riesgo de doble cargo.
- ~~Una reversa NO_APLICA tampoco deja registro.~~ **Corregido tras la revisión adversarial (hallazgo 1):** el supuesto "ningún cargo llega tarde" solo valía para la cuenta forzada. Un timeout real del cliente sobre una cuenta normal (por ejemplo, un cargo esperando el bloqueo de la fila) podía dejar el cargo aplicado después de una reversa NO_APLICA. Ahora:
  - cargo y reversa de una misma operación se serializan con `pg_advisory_xact_lock(hashtextextended(idOperacion))`, tomado antes que el bloqueo de la cuenta y en el mismo orden en ambos casos (sin interbloqueos);
  - una reversa NO_APLICA deja una marca en `reversa_sin_cargo`, y un cargo posterior de la operación responde 409 `CARGO_REVERSADO`.
- `GET /cuentas` del simulador no valida la pertenencia. Representa un sistema externo, y quien lo consulta (el BFF con el RUT de la sesión, y ms-operaciones) es responsable de RN-02.
- Los IT de timeout usan tiempo real acotado (300 ms), porque lo que se prueba es justamente el timeout del cliente. No hay `Thread.sleep` en los tests: la espera está en el código del simulador.
- Para HU-03: ms-operaciones necesita el RUT de la empresa activa para validar RN-02. Hoy el JWT interno trae `empresaId` y no el RUT, así que se resolverá en la spec de HU-03 (que el BFF lo envíe, o agregarlo al JWT).
