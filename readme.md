## Índice

0. [Ficha del proyecto](#0-ficha-del-proyecto)
1. [Descripción general del producto](#1-descripción-general-del-producto)
2. [Arquitectura del sistema](#2-arquitectura-del-sistema)
3. [Modelo de datos](#3-modelo-de-datos)
4. [Especificación de la API](#4-especificación-de-la-api)
5. [Historias de usuario](#5-historias-de-usuario)
6. [Tickets de trabajo](#6-tickets-de-trabajo)
7. [Pull requests](#7-pull-requests)

---

## 0. Ficha del proyecto

### **0.1. Tu nombre completo:**

Marco Bello

### **0.2. Nombre del proyecto:**

**Transferencias de Alto Valor** — Portal Empresas de **Banco Austral** (banco ficticio).

### **0.3. Descripción breve del proyecto:**

Simulación del flujo de **Transferencias de Fondos de Alto Valor liquidadas vía LBTR** (Liquidación Bruta en Tiempo Real) del portal de banca empresas de un banco chileno ficticio, Banco Austral. El producto cubre el ciclo completo que realiza una empresa: **registro** de la transferencia, **firma** por apoderados según sus poderes legales (individual o en lote, con firmas conjuntas e individuales) y **liberación** de la operación hasta el cargo en cuenta corriente. Incluye perfilamiento de usuarios por empresa, doble factor de autenticación (TOTP) para la firma y simuladores de los sistemas externos del banco (Firmas, Sociedades y Poderes y Core de cuentas corrientes). Todos los datos son inventados.

### **0.4. URL del proyecto:**

El proyecto se ejecuta **solo en local** mediante Docker Compose. Una vez levantado (ver [1.4](#14-instrucciones-de-instalación)) queda disponible en:

- Portal: `http://localhost:4200`
- Token virtual (demo): `http://localhost:4200/token-virtual`, con la sesión de un apoderado (HU-10)
- Bandeja de firma: `http://localhost:4200/firma`, con la sesión de un apoderado con `FIRMAR` (HU-04)
- Consulta de operaciones: `http://localhost:4200/consulta`, con la sesión de un usuario con `CONSULTAR` (HU-06)

- Bandeja de liberación: `http://localhost:4200/liberacion` y registro: `http://localhost:4200/registro`, con la sesión de un delegado (Ana)

> **Estado de la entrega final (2026-12-16).** Construido y probado, de extremo a extremo:
> - TEC-01: los 9 contenedores conectados con Docker Compose.
> - HU-01: login, sesión y menú perfilado. HU-02 en su **versión mínima** (decisión de Marco): sin selector, la empresa activa es la primera por razón social.
> - HU-03: registro de una transferencia.
> - HU-04: firma individual o en lote con la clave dinámica (TOTP) y los poderes de sim-firmas-poderes (HU-12b).
> - HU-05: liberación individual o en lote con cargo en el core, corte de las 16:00 y reversa por timeout.
> - HU-06: consulta con filtros y detalle con firmas e historial.
> - HU-07: anulación desde el detalle.
> - HU-08: caducidad automática a las 23:30 (job con ShedLock).
> - HU-10: token virtual web. HU-11 y HU-12a/b: catálogos y simuladores.
>
> **Fuera de esta entrega:** HU-09 (cargo programado de las 08:00), la conciliación de cargos, el selector de empresa (HU-02 completa) y la CLI del token (ADR-0001).
>
> **Tests:** 1.140 en los servicios Java (unitarios + integración con Testcontainers), 375 en el BFF, 191 en el frontend y 10 E2E con Playwright.
>
> Las secciones 2 a 6 describen lo construido. Las desviaciones del diseño original están anotadas en cada sección y en los "Avance" de los tickets.

**Evidencia de funcionamiento:**
- **Video demostrativo:** [https://youtu.be/JMwyOYUzlmE](https://youtu.be/JMwyOYUzlmE) (registro, firma conjunta con TOTP, liberación y anulación). Sus pasos están en el [recorrido de la demo](#recorrido-de-la-demo-el-del-video) de la §1.4.
- Capturas del portal en la [§1.3](#13-diseño-y-experiencia-de-usuario).
- Puesta en marcha reproducible desde un clon limpio ([§1.4](#14-instrucciones-de-instalación)), con los usuarios semilla y el E2E.

### 0.5. URL o archivo comprimido del repositorio

https://github.com/marco-bs-07/AI4Devs-finalproject

---

## 1. Descripción general del producto

### **1.1. Objetivo:**

**Propósito.** Permitir que las empresas clientes de Banco Austral envíen transferencias de alto valor a cuentas de otros bancos, liquidadas en tiempo real a través del sistema LBTR, con un esquema de **control dual** (quien registra no es necesariamente quien firma ni quien libera) que respete los **poderes legales** de los apoderados de cada empresa.

**Qué soluciona.**

- Las transferencias de alto valor tienen un riesgo operacional y de fraude alto. El banco debe garantizar que solo se cursen operaciones autorizadas por quienes tienen poderes suficientes, según la escritura de la sociedad (grupos de apoderados, firmas conjuntas o individuales y montos máximos por grupo).
- Las empresas necesitan **segregar funciones**: un administrativo (delegado) prepara las operaciones, los apoderados las autorizan y un usuario de tesorería las libera dentro del horario de corte.
- Se requiere trazabilidad completa de cada operación: quién la registró, quién firmó, quién liberó y por qué se rechazó o caducó.

**Para quién.**

| Usuario | Descripción |
|---|---|
| **Delegado** | Usuario de la empresa **sin poderes legales**. Puede registrar, liberar, consultar o anular operaciones si está perfilado para ello, pero **nunca firmar**. |
| **Apoderado** | Usuario con **poderes legales** sobre la empresa. Además de lo anterior (si está perfilado), puede **firmar** operaciones según los grupos de poderes a los que pertenece en cada cuenta. |

Un mismo usuario puede pertenecer a **varias empresas**, con un tipo (delegado o apoderado) y unas funcionalidades distintas en cada una.

**Objetivo académico.** El proyecto es el trabajo final del máster AI4Devs. Además del producto, busca medir cuánto se acelera un desarrollo guiado por IA de principio a fin (requisitos, historias de usuario, análisis, desarrollo y pruebas) frente al proceso tradicional con varios roles (PO, tech lead, desarrolladores y analista QA/certificación). Por eso replica el stack que se usa en el banco real: Angular, BFF Node y microservicios Java/Spring Boot.

### **1.2. Características y funcionalidades principales:**

#### 1.2.1. Glosario

| Término | Definición |
|---|---|
| **LBTR** | Liquidación Bruta en Tiempo Real: sistema de pagos de alto valor entre bancos. En este proyecto el abono y la liquidación LBTR **quedan fuera de alcance**; el flujo llega hasta el cargo en la cuenta corriente del cliente. |
| **Cuenta cargo** | Cuenta corriente de la empresa en Banco Austral desde la que salen los fondos. |
| **Fecha de curse** | Día en que debe ejecutarse la transferencia. |
| **Grupo de poderes** | Conjunto de apoderados definido por cuenta cargo, con un **monto límite** por operación y un tipo: **individual** (basta la firma de cualquiera de sus miembros) o **conjunto** (deben firmar todos sus miembros). |
| **Funcionalidad** | Permiso de menú/acción asignado a un usuario en una empresa: `REGISTRAR`, `FIRMAR`, `LIBERAR`, `ANULAR` y `CONSULTAR`. |
| **TOTP** | Clave dinámica de 6 dígitos (RFC 6238) generada por el token virtual del usuario. Se exige solo para firmar. |
| **Lote** | Selección de 1 a 10 operaciones que se firman o liberan en una sola acción. |

#### 1.2.2. Funcionalidades

**F1. Inicio de sesión y selección de empresa**
- Login con RUT y contraseña.
- Si el usuario pertenece a varias empresas, elige con cuál trabajar. Puede cambiar de empresa sin cerrar sesión. *(HU-02 quedó en su **versión mínima** también en la entrega final (decisión de Marco del 2026-12-16): sin selector, la empresa activa es la primera por razón social.)*
- El menú se construye según las funcionalidades del usuario **en la empresa activa**.

**F2. Registro de transferencia** (funcionalidad `REGISTRAR`)
- Campos: cuenta cargo, RUT beneficiario, nombre beneficiario, banco de abono, cuenta de abono, monto (CLP), fecha de curse y glosa (opcional).
- Validaciones en frontend **y** backend:
  - RUT válido según el algoritmo **módulo 11**.
  - La cuenta cargo pertenece a la empresa activa.
  - El banco de abono existe y participa en LBTR.
  - Monto mínimo **$1**. El monto **no** se valida contra los poderes en esta etapa.
  - La fecha de curse es **hoy o hasta 15 días corridos después**.
  - La fecha de curse es **día hábil** (de lunes a viernes y no feriado legal). Si no lo es, se bloquea el registro con el mensaje *"Debe seleccionar una fecha hábil"*.
  - El usuario tiene la funcionalidad `REGISTRAR` en la empresa activa.
- La operación queda en estado **REGISTRADA**. Las operaciones **no se pueden editar**.

**F3. Firma de operaciones** (funcionalidad `FIRMAR`; solo apoderados)
- Bandeja con las operaciones en **REGISTRADA** o **FIRMA PARCIAL** de la empresa activa que todavía se pueden firmar (fecha no vencida y, si es hoy, antes de las 16:00) y que el usuario **aún no firmó**. No se filtra por los poderes del usuario: si no los tiene, la firma se rechaza con `SIN_PODERES`.
- **Fechas:** no se firma una operación con fecha de curse vencida (`ESTADO_INVALIDO`, "La fecha de curse ya pasó") ni, desde las **16:00**, una con fecha de curse de hoy (`CORTE_HORARIO`): ya no se podría liberar. Ninguna de las dos aparece en la bandeja.
- Se firma una operación o un **lote de hasta 10**, con validación de **TOTP**.
- Cada firma la evalúa el simulador de **Firmas, Sociedades y Poderes**:
  - Si el firmante no pertenece a ningún grupo de la cuenta cargo, se rechaza con `SIN_PODERES`.
  - Si ninguno de sus grupos tiene un límite ≥ monto, se rechaza con `MONTO_EXCEDIDO`.
  - Si ya había firmado esa operación, se rechaza con `FIRMA_DUPLICADA`.
  - Si se acepta, se comprueba si con las firmas acumuladas algún grupo con límite ≥ monto queda **completo** (regla de *mejor combinación*):
    - **Grupo individual:** basta un miembro.
    - **Grupo conjunto:** deben haber firmado todos sus miembros.
    - Las firmas se acumulan: cuentan las de todos los firmantes previos, aunque hayan firmado por grupos distintos. Pero un grupo solo se completa con sus propios miembros (algoritmo de §2.2).
  - Resultado: **FIRMADA** si algún grupo queda completo, o **FIRMA PARCIAL** si no.
- Una firma rechazada **no cambia el estado de la operación**: otro apoderado puede firmarla.
- En un lote, cada operación se evalúa por separado: solo fallan las operaciones con problemas y se informa el resultado de cada una.

**F4. Liberación de operaciones** (funcionalidad `LIBERAR`; delegados o apoderados)
- Bandeja con las operaciones **FIRMADAS** de la empresa activa, sin cargo en curso y con fecha de curse no vencida. Desde las **16:00**, las de hoy aparecen **deshabilitadas**, con una alerta de corte; las de fecha futura se pueden seleccionar.
- Encima de la bandeja, los **saldos disponibles** de todas las cuentas corrientes de la empresa activa (cuenta enmascarada, saldo y la etiqueta "Bloqueada"). Son informativos: el core decide al cargar. Si el core no responde, la bandeja se muestra igual, con el aviso "Saldos no disponibles".
- Se libera una operación o un **lote de hasta 10**, con confirmación explícita del usuario ("Va a liberar N operaciones por un total de $X"), sin TOTP.
- **Fecha de curse = hoy:** solo antes de las **16:00** (hora de Chile; desde las 16:00, `CORTE_HORARIO`). Se ejecuta el **cargo inmediato** en el core de cuentas corrientes:
  - **Cargo OK:** la operación queda **LIBERADA** con el cargo **APLICADO**.
  - **Saldo insuficiente** o **cuenta bloqueada:** la operación queda **RECHAZADA**, con el motivo y el cargo **RECHAZADO**.
  - **Timeout del core** (o cualquier respuesta que no confirme el resultado): se instruye la **reversa** del cargo y la operación queda **RECHAZADA** (`TIMEOUT_CORE`) con el cargo **REVERSADO**. **No se reintenta.** Si la reversa también falla, el cargo queda `EN_PROCESO` (indeterminado) para una conciliación futura.
- **Fecha de curse futura:** se puede liberar a cualquier hora. La operación queda **LIBERADA con cargo programado** (`PENDIENTE`). El día de curse, un proceso automático (08:00) ejecuta el cargo. Si falla, la operación pasa a **RECHAZADA** con las mismas reglas. *(HU-09 quedó **fuera de la entrega final** (decisión de Marco del 2026-12-16; ADR-0001). **El cargo programado no se ejecuta:** la operación queda LIBERADA / `PENDIENTE` y, si llega su fecha de curse, la caducidad de las 23:30 la deja CADUCADA con "Cargo no ejecutado" (HU-08).)*
- Una fecha de curse vencida se rechaza con `ESTADO_INVALIDO` ("La fecha de curse ya pasó").
- En un lote, cada operación se procesa por separado y se informa el resultado de cada una. Si el lote supera su plazo (8 s), las operaciones que faltan no se intentan: responden `SERVICIO_NO_DISPONIBLE` y siguen FIRMADAS.

**F5. Consulta y detalle** (funcionalidad `CONSULTAR`, HU-06)
- Listado de operaciones de la empresa activa, de la última registrada a la primera, 20 por página (10, 20 o 50). Filtros opcionales por estado y por **fecha de curse** (desde y/o hasta, ambos incluidos, rango de hasta 366 días). Sin filtros se listan todas. Los filtros quedan en la URL: al volver desde el detalle se conserva el listado.
- El detalle muestra los datos, el estado del cargo (con el motivo de rechazo), las firmas (quién firmó, cuándo y con qué grupo se completó), quién liberó o intentó liberar y el **historial completo**, incluidas las firmas rechazadas. Cada paso muestra el **nombre y el RUT** del usuario; si ms-usuarios no responde, el detalle se muestra igual, sin nombres.
- La consulta muestra las cuentas **completas** (decisión de Marco en HU-06); las bandejas y los logs siguen enmascarándolas.
- El aviso de éxito del registro ofrece "Ver detalle" a quien tiene `CONSULTAR`.

**F6. Anulación** (funcionalidad `ANULAR`, HU-07)
- Se permite en **REGISTRADA**, **FIRMA PARCIAL** o **FIRMADA**, con el cargo `SIN_CARGO` y la fecha de curse desde hoy. La operación pasa a **ANULADA** y deja el evento `ANULACION` en el historial, con quién la anuló.
- No se anula una FIRMADA con el cargo `EN_PROCESO` (liberación en curso o cargo indeterminado), ni una LIBERADA, aunque su cargo esté `PENDIENTE`. Tampoco una operación con fecha de curse vencida: queda para la caducidad (F7).
- La puede anular cualquier usuario con `ANULAR` en la empresa activa, aunque no la haya registrado. No pide motivo y no tiene corte horario.
- Se anula de a una, con el botón "Anular operación" del detalle de la consulta y un diálogo de confirmación. Una operación anulada sale de las bandejas de firma y de liberación.

**F7. Caducidad automática** (HU-08)
- Todos los días a las **23:30 de Chile** un proceso de ms-operaciones caduca las operaciones con fecha de curse **hoy o anterior** que no se liberaron: REGISTRADA, FIRMA PARCIAL o FIRMADA con el cargo `SIN_CARGO`. Pasan a **CADUCADA** y dejan el evento `CADUCIDAD` en el historial, sin usuario ("Proceso automático").
- También caduca una **LIBERADA con el cargo `PENDIENTE`**: el cargo programado no llegó a ejecutarse (decisión de Marco en HU-07, reconfirmada en HU-08). Su cargo pasa a `SIN_CARGO` y el evento lleva el detalle "Cargo no ejecutado".
- Las de fechas anteriores (por ejemplo, si el servicio estaba caído a las 23:30) caducan en la siguiente ejecución. Una FIRMADA con el cargo `EN_PROCESO` no caduca: su resultado en el core es incierto y queda para la conciliación.
- Con varias instancias corre una sola vez (ShedLock). Cada operación se guarda en su propia transacción con control de versión, como la anulación: no pisa una anulación, una firma ni una liberación concurrentes, y una falla en una operación no detiene a las demás.

**F8. Token virtual (demo)**
- Pantalla `/token-virtual` del portal que simula la app de token del banco (HU-10): muestra la clave dinámica vigente **del usuario conectado**, con la cuenta regresiva de 30 s, y se renueva sola. Requiere sesión y solo la ven los **apoderados** de la empresa activa; para ver el código de otro apoderado hay que iniciar sesión con él. Consultarla no renueva la sesión. La CLI quedó fuera por el recorte de ADR-0001.

**F9. Simuladores y catálogos**
- **sim-firmas-poderes:** grupos de apoderados por cuenta y evaluación de firmas.
- **sim-core-cuentas:** cuentas corrientes, saldos, estados, cargos y reversas. Escenarios forzados: saldo insuficiente, cuenta bloqueada y timeout.
- **ms-feriados:** feriados legales y regla de día hábil, reutilizable por otros productos.
- **ms-bancos:** catálogo de bancos y servicios en los que participan (LBTR, TEF), reutilizable por otros productos.

#### 1.2.3. Máquina de estados de la operación

```mermaid
stateDiagram-v2
    [*] --> REGISTRADA : Registrar
    REGISTRADA --> FIRMA_PARCIAL : Firma aceptada, ningún grupo completo
    REGISTRADA --> FIRMADA : Firma aceptada, grupo completo
    FIRMA_PARCIAL --> FIRMA_PARCIAL : Firma aceptada, ningún grupo completo
    FIRMA_PARCIAL --> FIRMADA : Firma aceptada, grupo completo
    FIRMADA --> LIBERADA : Liberar (cargo OK o cargo programado)
    FIRMADA --> RECHAZADA : Cargo inmediato falla
    LIBERADA --> RECHAZADA : Cargo programado falla
    REGISTRADA --> ANULADA : Anular [fecha de curse ≥ hoy]
    FIRMA_PARCIAL --> ANULADA : Anular [fecha de curse ≥ hoy]
    FIRMADA --> ANULADA : Anular [SIN_CARGO, fecha de curse ≥ hoy]
    REGISTRADA --> CADUCADA : 23:30 del día de curse o posterior
    FIRMA_PARCIAL --> CADUCADA : 23:30 del día de curse o posterior
    FIRMADA --> CADUCADA : 23:30 del día de curse o posterior [SIN_CARGO]
    LIBERADA --> CADUCADA : 23:30 del día de curse o posterior [cargo PENDIENTE]
    LIBERADA --> [*]
    RECHAZADA --> [*]
    ANULADA --> [*]
    CADUCADA --> [*]
```

Junto al estado de la operación se guarda el **estado del cargo** (`SIN_CARGO`, `PENDIENTE`, `EN_PROCESO`, `APLICADO`, `RECHAZADO`, `REVERSADO`). Así se distingue una operación liberada con cargo aplicado de una liberada con cargo programado, y se puede conciliar con el core si un servicio cae a mitad del proceso.

#### 1.2.4. Reglas de negocio

| ID | Regla |
|---|---|
| RN-01 | El RUT del beneficiario debe ser válido según el algoritmo módulo 11. |
| RN-02 | La cuenta cargo debe pertenecer a la empresa activa del usuario (titular = RUT empresa). |
| RN-03 | Monto en CLP, entero, mínimo $1. Sin máximo en el registro. |
| RN-04 | La fecha de curse debe estar entre hoy y hoy + 15 días corridos. |
| RN-05 | La fecha de curse debe ser día hábil: de lunes a viernes y no feriado legal ni bancario (31 de diciembre). |
| RN-06 | El banco de abono debe estar vigente y habilitado para el servicio LBTR. |
| RN-07 | Cada acción exige la funcionalidad correspondiente en la empresa activa. Se valida en el BFF y de nuevo en el microservicio. |
| RN-08 | Solo un usuario de tipo APODERADO en la empresa puede firmar. |
| RN-09 | Un firmante sin grupo en la cuenta cargo se rechaza con `SIN_PODERES`. |
| RN-10 | Un firmante sin ningún grupo con límite ≥ monto se rechaza con `MONTO_EXCEDIDO`. |
| RN-11 | Un usuario no puede firmar dos veces la misma operación (`FIRMA_DUPLICADA`). |
| RN-12 | La operación queda FIRMADA cuando algún grupo con límite ≥ monto está completo: un miembro si es individual o todos sus miembros si es conjunto. Si no, queda en FIRMA PARCIAL. |
| RN-13 | Una firma rechazada no altera el estado de la operación. |
| RN-14 | Un lote tiene entre 1 y 10 operaciones; cada una se procesa y responde de forma independiente. |
| RN-15 | Firmar exige un TOTP válido; un mismo código no puede usarse dos veces. Liberar **no** exige TOTP. |
| RN-16 | Las operaciones con fecha de curse = hoy solo se liberan antes de las 16:00 (America/Santiago); desde las 16:00, `CORTE_HORARIO`. |
| RN-17 | Las operaciones con fecha de curse futura se liberan a cualquier hora; el cargo se ejecuta a las 08:00 del día de curse (HU-09, fuera de esta entrega por ADR-0001). |
| RN-18 | Si el cargo falla por saldo insuficiente o cuenta bloqueada, la operación queda RECHAZADA. |
| RN-19 | Si el cargo da timeout, se instruye la reversa y la operación queda RECHAZADA, sin reintento. |
| RN-20 | Solo se anulan operaciones en REGISTRADA, FIRMA PARCIAL o FIRMADA, con el cargo `SIN_CARGO` y la fecha de curse desde hoy en Chile (HU-07). |
| RN-21 | A las 23:30 (America/Santiago) caducan las operaciones con fecha de curse hoy o anterior que no se liberaron: REGISTRADA, FIRMA PARCIAL o FIRMADA sin cargo, y LIBERADA con el cargo `PENDIENTE` (su cargo pasa a `SIN_CARGO`). Una FIRMADA con el cargo `EN_PROCESO` no caduca (HU-08). |
| RN-22 | Las operaciones no se pueden editar. |

#### 1.2.5. Fuera de alcance

- Abono en el banco destino, mensajería y liquidación LBTR (otro sistema del banco).
- Módulo de administración de usuarios, empresas, perfiles o poderes: todo se carga con **datos semilla**.
- Edición de operaciones y reintentos de liberación.
- Despliegue en la nube: el proyecto se ejecuta solo en local.
- Notificaciones por correo y otras monedas distintas del peso chileno.
- Feriados posteriores a 2027 y feriados regionales. Desde el 17-12-2027, el rango de fechas de curse (hoy..hoy+15) llega a 2028 y el catálogo de feriados responde 422 `CALENDARIO_NO_DISPONIBLE` y el registro de una operación lo traduce a `FECHA_FUERA_RANGO`: un año nuevo se agrega con una migración de ms-feriados.

### **1.3. Diseño y experiencia de usuario:**

> Capturas del portal construido (entrega final, datos semilla y operaciones creadas por el E2E). Después se mantienen el flujo de navegación y los wireframes de la etapa de definición.

#### Capturas

| | |
|---|---|
| ![Login con RUT y contraseña](docs/capturas/01-login.png) **Login** (HU-01) | ![Inicio con el menú perfilado de Ana](docs/capturas/02-inicio-menu.png) **Inicio y menú perfilado** de Ana, delegada (HU-01/02) |
| ![Formulario de registro](docs/capturas/03-registro.png) **Registro de transferencia** (HU-03) | ![Bandeja de firma de Carla](docs/capturas/04-bandeja-firma.png) **Bandeja de firma** de Carla, apoderada (HU-04) |
| ![Diálogo de la clave dinámica](docs/capturas/05-firma-clave-dinamica.png) **Firma con clave dinámica** (HU-04) | ![Token virtual de Carla](docs/capturas/06-token-virtual.png) **Token virtual** (HU-10) |
| ![Bandeja de liberación con saldos](docs/capturas/07-bandeja-liberacion.png) **Bandeja de liberación**, con los saldos y el corte de las 16:00 (HU-05) | ![Consulta de operaciones](docs/capturas/08-consulta.png) **Consulta de operaciones** (HU-06) |
| ![Detalle con firmas e historial](docs/capturas/09-detalle-historial.png) **Detalle** con firmas, liberación e historial (HU-06) | |

#### Flujo de navegación

```mermaid
flowchart LR
    A[Login<br/>RUT + contraseña] --> B{¿Varias empresas?}
    B -- Sí --> C[Selección de empresa]
    B -- No --> D[Inicio con menú perfilado]
    C --> D
    D --> E[Registrar transferencia]
    D --> F[Bandeja de firma]
    D --> G[Bandeja de liberación]
    D --> H[Consulta de operaciones]
    F --> F1[Modal TOTP] --> F2[Resultado por operación]
    G --> G1[Modal de confirmación] --> G2[Resultado por operación]
    H --> H1[Detalle + historial] --> H2[Anular]
```

> La selección de empresa no existe (HU-02 mínima, también en la entrega final). El login lleva directo al inicio con la primera empresa por razón social. Todas las opciones del menú están construidas.

#### Wireframes

**Registro de transferencia**
```
┌─────────────────────────────────────────────────────────────────┐
│ Banco Austral · Empresas      Inversiones Los Robles SpA ▼  Ana │
├──────────────┬──────────────────────────────────────────────────┤
│ ▸ Registrar  │  Nueva Transferencia de Alto Valor               │
│   Firmar     │                                                  │
│   Liberar    │  Cuenta cargo     [ 0011223344 · $2.000.000.000 ▼]│
│   Consultar  │  RUT beneficiario [ 76.543.210-3 ]               │
│              │  Nombre benef.    [ Servicios Andes SpA      ]   │
│              │  Banco abono      [ Banco Cordillera        ▼]   │
│              │  Cuenta abono     [ 987654321 ]                  │
│              │  Monto (CLP)      [ $ 120.000.000 ]              │
│              │  Fecha de curse   [ 27/10/2026 📅 ] (solo hábiles)│
│              │  Glosa            [ Pago proveedor oct.      ]   │
│              │                                                  │
│              │                    [ Cancelar ]  [ Registrar ]   │
└──────────────┴──────────────────────────────────────────────────┘
```

**Bandeja de firma (lote)**
```
┌──────────────────────────────────────────────────────────────────┐
│ Operaciones por firmar                      Seleccionadas: 3/10  │
├───┬────────┬──────────────┬───────────────┬─────────┬────────────┤
│ ☑ │ N° Op. │ Beneficiario │ Monto         │ Curse   │ Estado     │
│ ☑ │ 1024   │ Servicios... │ $120.000.000  │ 27/10   │ Registrada │
│ ☑ │ 1025   │ Transportes. │ $ 45.000.000  │ 27/10   │ Firma parc.│
│ ☑ │ 1026   │ Constructora │ $800.000.000  │ 28/10   │ Registrada │
│ ☐ │ 1027   │ Agrícola ... │ $  3.500.000  │ 30/10   │ Registrada │
├───┴────────┴──────────────┴───────────────┴─────────┴────────────┤
│                                         [ Firmar seleccionadas ] │
└──────────────────────────────────────────────────────────────────┘
        ┌──────────────────────────────────┐
        │ Ingrese su clave dinámica        │
        │      [ _ _ _ _ _ _ ]             │
        │        [ Cancelar ] [ Confirmar ]│
        └──────────────────────────────────┘
```

**Resultado del lote**
```
┌──────────────────────────────────────────────────────────────┐
│ Resultado de la firma                                        │
│ ✔ 1024  Firmada (grupo "Gerencia General")                   │
│ ◐ 1025  Firma parcial (faltan firmas del grupo "Directorio") │
│ ✖ 1026  Rechazada: monto excedido para sus poderes           │
│                                              [ Aceptar ]     │
└──────────────────────────────────────────────────────────────┘
```

**Pautas de UX**
- Se muestran solo los menús de las funcionalidades del usuario en la empresa activa.
- El selector de fecha deshabilita fines de semana, feriados y fechas fuera de rango.
- El RUT se formatea mientras se escribe (`76.543.210-3`) y los montos con separador de miles.
- Toda acción masiva termina con un resumen por operación; nunca un error genérico.
- Desde las 16:00, la bandeja de liberación muestra una alerta de corte horario y deshabilita las operaciones con fecha de hoy.

### **1.4. Instrucciones de instalación:**

> Instrucciones validadas el 2026-12-16 en un clon limpio de la rama `final-project-marco-bello`: con solo estos pasos, los 9 contenedores quedan `healthy`, el login de Ana funciona y el E2E pasa.

#### Requisitos

| Herramienta | Versión | Uso |
|---|---|---|
| Docker Engine + Docker Compose v2 | 27+ | Levantar todo el sistema (obligatorio) |
| Git | 2.40+ | Clonar el repositorio |
| bash + openssl | cualquiera | `scripts/generar-env.sh` (en Windows: WSL o Git Bash) |
| JDK | 25 | Solo para desarrollar los microservicios fuera de Docker |
| Node.js | 22 LTS | Solo para desarrollar el BFF/frontend fuera de Docker |
| Angular CLI | 20 | Solo para desarrollo del frontend |

Memoria recomendada para Docker: **6 GB** (6 JVM + PostgreSQL + Node).

#### Puesta en marcha

```bash
# 1. Clonar
git clone https://github.com/marco-bs-07/AI4Devs-finalproject.git
cd AI4Devs-finalproject

# 2. Variables de entorno: genera .env desde .env.example con claves aleatorias
#    de desarrollo (contraseñas de BD, secretos JWT y clave de cifrado TOTP)
./scripts/generar-env.sh

# 3. Construir y levantar (la primera vez tarda varios minutos)
docker compose up --build -d

# 4. Verificar que los 9 contenedores estén "healthy"
docker compose ps

# 5. Abrir el portal e ingresar con un usuario semilla (tabla "Datos semilla"),
#    p. ej. RUT 12.345.678-5 / Austral2026!
#    http://localhost:4200
#    El estado de los servicios está en /estado (requiere sesión); sin sesión:
#    curl http://localhost:4200/api/v1/salud/vivo
```

Para reiniciar los datos: `docker compose down -v` (borra el volumen; al volver a levantar se recrean schemas y semillas). Hágalo antes de una demo o del E2E: las operaciones de la semilla caducan a las 23:30 de su fecha de curse (HU-08). Si se regenera `.env`, también hay que borrar el volumen, porque las contraseñas de BD se fijan al crearlo.

Variables de `.env` (todas obligatorias salvo `COOKIE_SECURE`; `generar-env.sh` las completa):

| Variable | Uso |
|---|---|
| `POSTGRES_PASSWORD`, `DB_PASSWORD_*` | Superusuario de PostgreSQL y un usuario por servicio |
| `JWT_SESION_SECRET` | Firma de la cookie de sesión `TAV_SESSION` (≥ 32 bytes) |
| `JWT_INTERNO_SECRET` | Firma del JWT interno BFF → servicios (≥ 32 bytes, distinto del de sesión) |
| `TOTP_CIPHER_KEY` | Cifrado AES-256-GCM de las semillas TOTP (desde HU-10) |
| `COOKIE_SECURE` | Opcional (comentada en `.env.example`). `true` marca la cookie como `Secure` (detrás de HTTPS); en local, por defecto `false` |

Al arrancar:
1. PostgreSQL ejecuta `db/init/01-schemas.sh`, que crea un **schema y un usuario por servicio**, con permisos solo sobre su schema.
2. Cada microservicio ejecuta sus **migraciones Flyway** (`V*__*.sql`) y, con los perfiles `local` o `demo` (el compose activa ambos), sus **semillas** (`db/seed`).
3. El frontend (nginx) publica el portal en `http://localhost:4200` y redirige `/api` al BFF.

#### Servicios y puertos

| Servicio | Puerto interno | Publicado en host |
|---|---|---|
| frontend (nginx + Angular) | 80 | **4200** |
| bff | 3000 | no (solo vía nginx) |
| ms-usuarios | 8081 | no |
| ms-operaciones | 8082 | no |
| ms-feriados | 8083 | no |
| ms-bancos | 8084 | no |
| sim-firmas-poderes | 8085 | no |
| sim-core-cuentas | 8086 | no |
| postgres | 5432 | no (sí con `docker-compose.dev.yml`) |

Para desarrollo se usa `docker compose -f docker-compose.yml -f docker-compose.dev.yml up`, que publica todos los puertos. El Swagger UI (`/swagger-ui.html`) y `/v3/api-docs` de cada microservicio exigen el JWT interno (filtro de `tav-comun`), así que no se abren directamente desde el navegador; sin token responden 401 `TOKEN_INTERNO_INVALIDO`.

#### Datos semilla

Contraseña de todos los usuarios de demo: `Austral2026!`.

| Usuario (RUT) | Nombre | Empresa | Tipo | Funcionalidades | Escenario |
|---|---|---|---|---|---|
| 12.345.678-5 | Ana Delegada | Los Robles | Delegado | REGISTRAR, LIBERAR, CONSULTAR, ANULAR | Registra y libera; no puede firmar |
| 13.579.246-2 | Bruno Apoderado | Los Robles | Apoderado | FIRMAR, CONSULTAR | Grupo **individual** "Gerencia General", límite $50.000.000 |
| 15.975.346-8 | Carla Apoderada | Los Robles | Apoderado | FIRMAR, LIBERAR, CONSULTAR | Grupo **conjunto** "Directorio" con Diego, límite $500.000.000 |
| 16.482.937-5 | Diego Apoderado | Los Robles | Apoderado | FIRMAR, CONSULTAR | Grupo conjunto "Directorio" |
| 18.765.432-7 | Elena Apoderada | Los Robles / Comercial Pacífico | Apoderado / Delegado | FIRMAR / REGISTRAR, CONSULTAR | Grupo individual "Jefatura", límite $5.000.000 (monto excedido). Usuario multiempresa |
| 9.876.543-3 | Felipe Sinpoder | Los Robles | Apoderado | FIRMAR, CONSULTAR | Sin grupo en las cuentas (sin poderes) |

> Los grupos de poder de la columna **Escenario** se cargan en sim-firmas-poderes (HU-12b) **en las 4 cuentas de Los Robles** (`0011223344` a `0011223347`), para poder firmar también las operaciones de los escenarios de saldo insuficiente, bloqueo y timeout de HU-05. Comercial Pacífico no tiene grupos, porque no tiene apoderados: firmar sus operaciones da `SIN_PODERES`. Elena entra siempre con Comercial Pacífico (como delegada, con REGISTRAR), porque no hay cambio de empresa (HU-02 mínima).

| Empresa | RUT | Cuentas (core) |
|---|---|---|
| Inversiones Los Robles SpA | 76.123.456-0 | `0011223344` saldo $2.000.000.000 · `0011223345` saldo $1.000.000 (saldo insuficiente) · `0011223346` saldo $500.000.000, **bloqueada** · `0011223347` saldo $500.000.000, **simula timeout** |
| Comercial Pacífico Ltda. | 77.654.321-7 | `0022334455` saldo $300.000.000 |

Catálogos:
- **Feriados** legales de Chile 2026–2027, más el 31 de diciembre bancario. Están en la migración V2 de ms-feriados, así que se cargan con cualquier perfil; no se incluyen los feriados regionales.
- **Bancos** ficticios (semilla de ms-bancos):

| Código | Banco | LBTR | TEF | Escenario |
|---|---|---|---|---|
| 101 | Banco Austral | ✔ | ✔ | Transferencia LBTR al mismo banco |
| 102 | Banco Cordillera | ✔ | ✔ | |
| 103 | Banco Valle Central | ✔ | ✔ | |
| 104 | Banco Litoral | ✔ | — | |
| 105 | Banco Patagonia Norte | — | ✔ | Solo TEF |
| 106 | Banco Andino | deshabilitado | ✔ | Vigente, pero deshabilitado para LBTR |
| 107 | Banco Boreal | ✔ | ✔ | **No vigente**: no aparece en ningún servicio |

#### Token virtual

- Web: iniciar sesión con un apoderado (por ejemplo, Carla `15.975.346-8`) y abrir **Token virtual** en el menú (`http://localhost:4200/token-virtual`). Cada usuario ve solo su propio código; los delegados no tienen token.
- Las semillas TOTP se generan al arrancar ms-usuarios con los perfiles `local` o `demo`, cifradas con `TOTP_CIPHER_KEY`, para los usuarios que son apoderados en alguna empresa (Bruno, Carla, Diego, Elena y Felipe). Si la clave cambia, las semillas que ya no se pueden descifrar se regeneran.
- El código se obtiene de `GET /usuarios/{id}/totp/actual`, que solo existe con el perfil `demo` (el del compose). Sin ese perfil, la pantalla dice "El token virtual no está disponible en esta instalación".
- La CLI queda fuera de alcance (recorte, ADR-0001).

#### Operaciones de demo (firma)

ms-operaciones carga con `local`/`demo` 4 operaciones de Inversiones Los Robles en la cuenta `0011223344`, registradas por Ana, para probar la firma (HU-04):

| Monto | Estado | Para probar |
|---|---|---|
| $10.000.000 | REGISTRADA | Bruno completa con "Gerencia General". El límite de Elena (E3, `MONTO_EXCEDIDO`) solo se prueba en los tests del servicio: en el portal su empresa activa es Comercial Pacífico, donde es delegada, hasta que exista el selector de empresa (HU-02 completa) |
| $40.000.000 | FIRMA_PARCIAL (firmó Diego) | Carla completa "Directorio" o Bruno con "Gerencia General" |
| $120.000.000 | REGISTRADA | Firma conjunta de Carla y Diego |
| $800.000.000 | REGISTRADA | Monto excedido para todos |

La fecha de curse es el **primer día hábil posterior al primer arranque** (hora de Chile). Con los días vencen, salen de la bandeja y quedan **CADUCADAS** a las 23:30 de su fecha de curse (HU-08): `docker compose down -v` las regenera.

#### Operaciones de demo (liberación)

ms-operaciones carga con `local`/`demo` 4 operaciones **FIRMADAS** de Inversiones Los Robles (registradas por Ana y firmadas por Bruno con "Gerencia General"), una por cuenta de escenario del core, para probar la liberación (HU-05) con Ana o Carla en **Liberar**:

| Cuenta | Monto | Resultado al liberar hoy antes de las 16:00 |
|---|---|---|
| `0011223344` | $30.000.000 | LIBERADA, cargo aplicado (el saldo del encabezado baja $30.000.000) |
| `0011223345` | $10.000.000 | RECHAZADA: saldo insuficiente |
| `0011223346` | $20.000.000 | RECHAZADA: cuenta bloqueada |
| `0011223347` | $25.000.000 | RECHAZADA: el core no confirmó el cargo (timeout de 3 s); se instruye la reversa, sin reintento |

La fecha de curse es la del **día en que se aplica la semilla** si es hábil, o el próximo día hábil (hora de Chile). Los resultados del core solo se ven ese mismo día antes de las 16:00: después aparecen deshabilitadas por el corte, y si la fecha es futura quedan LIBERADAS con cargo programado. **El día de la demo, `docker compose down -v`** regenera la semilla con la fecha del día y restaura los saldos (cada liberación descuenta el monto de la cuenta). Hay que hacerlo también antes de correr el E2E: a las 23:30 de su fecha de curse, la caducidad (HU-08) deja las operaciones de la semilla en CADUCADA. En esta entrega el cargo programado de las 08:00 (HU-09) no se ejecuta y no existe el job de conciliación (ADR-0001).

#### Recorrido de la demo (el del video)

Es el recorrido del [video demostrativo](https://youtu.be/JMwyOYUzlmE). Contraseña de todos: `Austral2026!`.

Antes de empezar:
- Ejecute `docker compose down -v && docker compose up -d` **un día hábil antes de las 16:00** (hora de Chile), para que la semilla quede con la fecha del día y la liberación haga el cargo inmediato. Después de las 16:00 no se puede registrar ni liberar con fecha de hoy.
- Use **dos navegadores**, o uno normal y otro en incógnito: cada sesión es una cookie, y así no hay que cerrar sesión a cada paso.

| Paso | Usuario | Opción del menú | Qué hacer | Resultado esperado |
|---|---|---|---|---|
| 1 | Ana `12.345.678-5` (delegada) | Registrar | Registrar **dos** transferencias desde la cuenta `****3344`, con fecha de curse **hoy** (p. ej. $120.000.000 a Banco Cordillera). Anote los números | "Operación N° X registrada" (y N° Y) |
| 2 | Carla `15.975.346-8` (apoderada) | Token virtual → Firmar | Ver la clave dinámica; en Firmar, seleccionar la N° X, "Firmar seleccionadas" e ingresar la clave | **Firma parcial**: falta un integrante del grupo conjunto "Directorio" |
| 3 | Diego `16.482.937-5` (apoderado) | Token virtual → Firmar | Firmar la misma N° X con su propia clave | **Firmada**, con el grupo "Directorio" completo |
| 4 | Ana | Liberar | Seleccionar la N° X, "Liberar seleccionadas" y confirmar el diálogo | **Liberada (cargo aplicado)**; baja el saldo de `****3344` |
| 5 | Ana | Consultar | Abrir el detalle de la N° Y y presionar "Anular operación" → "Anular" | "Operación N° Y anulada"; el historial muestra el evento Anulación |

Ana no puede firmar (es delegada) y Carla sola no completa la firma de la N° X: el monto supera el límite del grupo individual de Bruno y solo lo cubre el grupo conjunto de Carla y Diego. Para ver además los rechazos del core, en el paso 4 seleccione también las 4 operaciones de la semilla de liberación (tabla de arriba). Para la caducidad sin esperar a las 23:30, vea la [§2.4](#24-infraestructura-y-despliegue).

#### Tests

```bash
cd services && ./mvnw verify                      # los 6 servicios: unitarios (*Test) + integración (*IT, Testcontainers; requiere Docker)
cd services && ./mvnw -pl ms-operaciones -am verify   # un solo servicio
cd bff && npm test                                # BFF (Jest + Supertest)
cd frontend && npm test                           # frontend (Jest + Angular Testing Library)
```

```bash
cd frontend && npm ci && npx playwright install chromium   # una vez (dependencias y navegador)
cd frontend && npm run e2e                         # E2E (Playwright) con el stack levantado
```

El E2E se ejecuta en local con el stack levantado (recorte: no corre en CI). En WSL/Linux, la primera vez puede faltar alguna librería del sistema para Chromium (en Ubuntu/WSL, `libasound2t64`): se instala una vez con `sudo apt-get install -y libasound2t64`. Si Chromium sigue sin arrancar, `cd frontend && sudo npx playwright install-deps chromium` instala todas sus dependencias.

#### Desarrollo sin Docker para el BFF o el frontend

```bash
# Solo postgres y los microservicios, con sus puertos publicados en el host
docker compose -f docker-compose.yml -f docker-compose.dev.yml up -d \
  ms-usuarios ms-operaciones ms-feriados ms-bancos sim-firmas-poderes sim-core-cuentas
cd bff && npm install && npm run dev:local        # BFF en :3000 apuntando a localhost:8081..8086
cd frontend && npm install && npm start           # http://localhost:4200 con proxy /api → localhost:3000
```

---

## 2. Arquitectura del Sistema

### **2.1. Diagrama de arquitectura:**

```mermaid
flowchart TB
    U([Usuario empresa<br/>navegador])

    subgraph Edge["Capa de presentación"]
        FE["frontend<br/>Angular 20 servido por nginx"]
    end

    subgraph BFFL["Backend for Frontend"]
        BFF["bff<br/>Node 22 + Express + TypeScript<br/>sesión JWT, autorización, validación del TOTP, orquestación"]
    end

    subgraph Core["Microservicios de negocio (Spring Boot 3.5 / Java 25)"]
        USR["ms-usuarios<br/>identidad, empresas, perfiles, TOTP"]
        OPE["ms-operaciones<br/>registro, firma, liberación, anulación,<br/>job de caducidad"]
    end

    subgraph Transversales["Servicios transversales (reutilizables)"]
        FER["ms-feriados<br/>feriados y día hábil"]
        BAN["ms-bancos<br/>catálogo de bancos y servicios"]
    end

    subgraph Simuladores["Simuladores de sistemas externos del banco"]
        POD["sim-firmas-poderes<br/>grupos de apoderados, evaluación de firma"]
        CORE["sim-core-cuentas<br/>cuentas, saldos, cargos, reversas"]
    end

    DB[("PostgreSQL 17<br/>un schema por servicio")]

    U -->|HTTPS / cookie httpOnly| FE
    FE -->|/api REST JSON| BFF
    BFF --> USR
    BFF --> OPE
    BFF --> FER
    BFF --> BAN
    BFF -->|catálogo de cuentas y saldos| CORE
    OPE --> FER
    OPE --> BAN
    OPE --> POD
    OPE --> CORE
    USR & OPE & FER & BAN & POD & CORE --> DB
```

**Patrón.** Arquitectura de **microservicios** con un **Backend for Frontend (BFF)**:

- **BFF:** es la única puerta de entrada del frontend. Gestiona la sesión, aplica el primer control de acceso y adapta las respuestas a lo que necesita la UI.
- **Database per service:** cada servicio tiene su propio *schema* y usuario de base de datos. Ningún servicio lee tablas de otro; las referencias entre servicios son lógicas, por identificador.
- **Arquitectura hexagonal** (puertos y adaptadores) dentro de cada microservicio Spring Boot: el dominio (por ejemplo, las reglas de firma o de corte horario) no depende de frameworks y se prueba de forma aislada.
- **Simuladores como adaptadores externos:** `sim-firmas-poderes` y `sim-core-cuentas` exponen el mismo tipo de contrato que tendrían los sistemas reales. Se podrían reemplazar sin tocar `ms-operaciones`.
- Comunicación **síncrona REST/JSON** entre servicios, con timeouts explícitos.
- Procesos programados (`@Scheduled` + ShedLock) en ms-operaciones. Hoy existe la caducidad de las 23:30 (HU-08); el cargo programado (HU-09) y la conciliación no se construyen en esta entrega.

**Por qué esta arquitectura.**
1. **Fidelidad con el entorno real** (Angular → BFF Node → microservicios Spring Boot en GKE). El objetivo del proyecto es comparar el desarrollo con IA frente al proceso tradicional; con un stack distinto la comparación no valdría.
2. **Responsabilidades claras.** La identidad y los perfiles, las operaciones, los catálogos transversales y los sistemas externos son dominios distintos, cada uno con un único dueño de sus datos.
3. **Reutilización.** `ms-feriados` y `ms-bancos` sirven a cualquier otro producto del portal (TEF, nóminas, etc.).
4. **Testabilidad.** Los simuladores permiten forzar escenarios difíciles de reproducir (saldo insuficiente, cuenta bloqueada, timeout, combinaciones de poderes) de forma determinista.

**Beneficios.** Despliegue y evolución independientes por servicio, aislamiento de fallos (un timeout del core no tumba el portal), dominio desacoplado del framework y seguridad por capas: solo el frontend se expone al host.

**Sacrificios y déficits.**
- **Complejidad operacional** muy superior a un monolito: 9 contenedores, más configuración, más *boilerplate* y más consumo de memoria (~6 GB en local).
- **Consistencia distribuida.** El cargo en el core y el cambio de estado en `ms-operaciones` no son una única transacción. Se mitiga con el estado de cargo `EN_PROCESO` guardado antes de llamar al core, con cargos idempotentes por `idOperacion` y con un job de conciliación.
- **Latencia de red** entre servicios en cada firma y liberación. Es aceptable con lotes de máximo 10.
- Más esfuerzo en **tests de contrato** entre servicios. Se cubren con stubs de WireMock en los tests de integración: sin Pact ni Spring Cloud Contract, por el recorte de ADR-0001.
- Para el tamaño del proyecto, un monolito modular sería más simple. Se acepta el sobrecoste para mantener la fidelidad con el entorno real.

### **2.2. Descripción de componentes principales:**

| Componente | Tecnología | Responsabilidad | Datos de los que es dueño |
|---|---|---|---|
| **frontend** | Angular 20 (standalone components, Signals, Reactive Forms), Angular Material, nginx | UI del portal: login, menú perfilado (sin selección de empresa: HU-02 mínima), registro, bandejas de firma y liberación, consulta y token virtual. Validaciones de formulario (RUT, fechas hábiles, montos). | — |
| **bff** | Node.js 22, Express, TypeScript, `jsonwebtoken`, `zod`, `helmet`, `pino` (sin `express-rate-limit`: recorte ADR-0001) | Login y emisión de la sesión (JWT en cookie httpOnly), empresa activa, menú, autorización por funcionalidad, validación de TOTP antes de firmar, orquestación de llamadas y propagación del contexto (JWT interno firmado) a los microservicios. | Sin base de datos |
| **ms-usuarios** | Spring Boot 3.5, Java 25, Spring Data JPA, Flyway; TOTP y AES-256-GCM con el JDK (`javax.crypto`, sin librerías externas; HU-10) | Autenticación (bcrypt), empresas del usuario con su tipo y funcionalidades, validación TOTP (RFC 6238) con antirreplay y semillas cifradas. (El bloqueo por intentos queda fuera por el recorte de ADR-0001.) | `usuario`, `empresa`, `usuario_empresa`, `funcionalidad`, `usuario_empresa_funcionalidad` |
| **ms-operaciones** | Spring Boot 3.5, Java 25, Spring Data JPA, Flyway, Spring `RestClient` con timeouts explícitos (connect 1 s, read 2 s; read 3 s para el cargo y la reversa en el core), un plazo total de 3 s por registro, 2 s por lote de firma y 8 s por lote de liberación (más un `statement_timeout` de 1 s por transacción), ShedLock 6.11 con `JdbcTemplateLockProvider` (HU-08) | Núcleo del negocio: registro con validaciones, firma en lote (consulta a poderes), liberación en lote (corte 16:00, cargo, reversa por timeout), anulación, consulta, historial. Job de caducidad a las 23:30 de Chile (HU-08). Pendientes: cargo programado 08:00 (HU-09, fuera de la entrega final) y conciliación de cargos cada 5 min (sin HU en esta entrega). | `operacion`, `firma`, `historial_estado`, `shedlock` |
| **ms-feriados** | Spring Boot 3.5, Java 25, Flyway, caché Caffeine | Feriados (legales o bancario, el 31-12) y regla de día hábil (de lunes a viernes y no feriado). | `feriado` |
| **ms-bancos** | Spring Boot 3.5, Java 25, Flyway, caché Caffeine | Catálogo de instituciones financieras y servicios de pago en los que participa cada una, con dos niveles de habilitación: el banco (`vigente`) y cada servicio (`habilitado`). | `banco`, `banco_servicio` |
| **sim-firmas-poderes** | Spring Boot 3.5, Java 25, Flyway | Simula el sistema Firmas, Sociedades y Poderes: grupos de apoderados por cuenta y evaluación *sin estado* de una firma con las firmas previas. | `grupo_poder`, `grupo_miembro` |
| **sim-core-cuentas** | Spring Boot 3.5, Java 25, Flyway | Simula el core de cuentas corrientes: cuentas por titular, cargos idempotentes, reversas y escenarios forzados (bloqueo, timeout). | `cuenta`, `movimiento` |
| **PostgreSQL** | PostgreSQL 17 | Persistencia, con un schema y un usuario por servicio. | — |
| **token-virtual** | Pantalla Angular (HU-10; la CLI quedó fuera por ADR-0001) | Muestra el TOTP vigente del apoderado conectado (perfil `demo`). | — |

#### Endpoints internos por servicio

> **Implementado en la entrega 2:**
> - ms-usuarios: `POST /usuarios/autenticar` y `GET /usuarios/{id}/empresas`;
> - ms-operaciones: `POST /operaciones`;
> - ms-feriados, ms-bancos y sim-core-cuentas: completos.
>
> **Implementado en la entrega final:** sim-firmas-poderes completo (HU-12b); en ms-usuarios, `POST /usuarios/{id}/totp/validar` y `GET /usuarios/{id}/totp/actual` (HU-10).
>
> **Implementado en la entrega final (HU-04):** en ms-operaciones, `POST /operaciones/firmas` y `GET /operaciones/bandeja-firma`; el BFF valida el TOTP con `totp/validar` antes de firmar.
>
> **Implementado en la entrega final (HU-05):** en ms-operaciones, `POST /operaciones/liberaciones` y `GET /operaciones/bandeja-liberacion`, que usan `POST /cargos`, `POST /cargos/{id}/reversa` y `GET /cuentas` de sim-core-cuentas.
>
> **Implementado en la entrega final (HU-06):** en ms-operaciones, `GET /operaciones` y `GET /operaciones/{id}`, y la cabecera `Location` del registro; en ms-usuarios, `GET /empresas/{empresaId}/usuarios`.
>
> **Implementado en la entrega final (HU-07):** en ms-operaciones, `POST /operaciones/{id}/anulacion`.

**ms-usuarios**

| Método y ruta | Función |
|---|---|
| `POST /usuarios/autenticar` | Verifica RUT y contraseña. Único endpoint que acepta el token de servicio del BFF (ADR-0003) |
| `GET /usuarios/{id}/empresas` | Empresas del usuario, con tipo y funcionalidades |
| `POST /usuarios/{id}/totp/validar` | `{codigo}` (6 dígitos ASCII) → `200 {valido}`. Ventana ±1 paso (±30 s) y antirreplay atómico (`UPDATE` condicional sobre `totp_ultimo_paso`). Sin semilla, semilla ilegible o código inválido → `valido: false`, nunca un error. Solo para el propio `{id}` (403 `ACCESO_DENEGADO`) |
| `GET /empresas/{empresaId}/usuarios` | Usuarios vinculados a la empresa, también los inactivos (para no perder los nombres del historial): `200 [{id, rut, nombre}]` ordenados por nombre. Solo para un JWT de usuario cuya empresa activa sea `{empresaId}` y que tenga `CONSULTAR` (403 `ACCESO_DENEGADO`; el token de servicio tampoco sirve). Lo usa el BFF para el detalle de la consulta (HU-06) |
| `GET /usuarios/{id}/totp/actual` | Solo con el perfil `demo` (sin él, 404 `RECURSO_NO_ENCONTRADO`): `200 {codigo, segundosRestantes}` del propio `{id}`, que además debe ser APODERADO en la empresa activa del JWT (403 `ACCESO_DENEGADO`). Sin semilla o usuario inexistente → 409 `TOTP_NO_CONFIGURADO`. No consume el código |

**ms-operaciones**

| Método y ruta | Función |
|---|---|
| `POST /operaciones` | Registrar: `201` con la operación y `Location: /operaciones/{id}` |
| `GET /operaciones?estado=&desde=&hasta=&pagina=&tamano=` | Listado de la empresa activa por número descendente: `200 {contenido: [OperacionResumen], pagina, tamano, totalElementos, totalPaginas}`. Filtros opcionales: estado y fecha de curse (ambos extremos incluidos, rango ≤ 366 días); `pagina` desde 0 y `tamano` de 1 a 50 (20 por defecto). Parámetros inválidos → 400 `SOLICITUD_INVALIDA` con todos los `errores[]` (`VALOR_INVALIDO`, `RANGO_INVALIDO`). Exige `CONSULTAR` (403) (HU-06) |
| `GET /operaciones/{id}` | Detalle con las firmas aceptadas y el historial completo en orden cronológico (el `REGISTRO` primero ante instantes iguales). Los usuarios van como id (`usuarioRegistroId`, `usuarioLiberacionId`, `usuarioId`). Inexistente, de otra empresa o id que no es UUID → 404 `OPERACION_NO_ENCONTRADA` (HU-06) |
| `POST /operaciones/firmas` | Firmar un lote de 1 a 10 (`{operacionIds}`; el TOTP ya lo validó el BFF): `200 {resumen, resultados[]}`, uno por operación y en el orden del request. Lote vacío, de más de 10, con repetidas o mal formado → 400 `LOTE_INVALIDO` (HU-04) |
| `GET /operaciones/bandeja-firma` | Bandeja de firma: REGISTRADA y FIRMA_PARCIAL de la empresa activa, firmables ahora y sin firma del usuario, por fecha de curse y número: `[{id, numero, cuentaCargo, nombreBeneficiario, bancoAbonoNombre, monto, fechaCurse, estado}]` (HU-04) |
| `POST /operaciones/liberaciones` | Liberar un lote de 1 a 10 (`{operacionIds}`, sin TOTP): `200 {resumen, resultados[]}`, uno por operación y en el orden del request, con `estadoCargo` y `fechaCurse`. Lote vacío, de más de 10, con repetidas o mal formado → 400 `LOTE_INVALIDO`. Plazo del lote: 8 s (`tav.liberacion.presupuesto`); las operaciones que no alcanzan a procesarse responden `SERVICIO_NO_DISPONIBLE` (HU-05) |
| `GET /operaciones/bandeja-liberacion` | Bandeja de liberación: `{corteHorario, saldos: [{cuenta, saldo, bloqueada}] \| null, operaciones: [{id, numero, cuentaCargo, nombreBeneficiario, bancoAbonoNombre, monto, fechaCurse, liberableAhora}]}`. Operaciones FIRMADAS con cargo `SIN_CARGO` y fecha de curse ≥ hoy de la empresa activa, por fecha de curse y número; `liberableAhora` es false para las de hoy desde las 16:00. `saldos` son todas las cuentas de la empresa según el core, o null si el core no respondió (HU-05) |
| `POST /operaciones/{id}/anulacion` | Anular, sin cuerpo (si llega uno, se ignora): `200` con la operación ANULADA. Exige `ANULAR` (403) antes de mirar el id. Inexistente, de otra empresa o id que no es UUID → 404 `OPERACION_NO_ENCONTRADA`. Estado distinto de REGISTRADA, FIRMA_PARCIAL o FIRMADA, cargo distinto de `SIN_CARGO` o fecha de curse vencida → 409 `ESTADO_INVALIDO` con el motivo en `detail`. Guarda con control de versión y, ante un conflicto, relee una vez (HU-07) |

**ms-feriados**

| Método y ruta | Función |
|---|---|
| `GET /feriados?desde=&hasta=` | Feriados del rango (máximo 366 días): `[{fecha, descripcion, tipo, irrenunciable}]` ordenados por fecha. Un año sin calendario cargado → 422 `CALENDARIO_NO_DISPONIBLE` |
| `GET /dias-habiles/{fecha}` | `{fecha, habil, motivo: FIN_DE_SEMANA \| FERIADO \| null}`. Un feriado en fin de semana se informa como `FERIADO` |

**ms-bancos**

| Método y ruta | Función |
|---|---|
| `GET /bancos?servicio=LBTR` | Bancos vigentes y habilitados en el servicio, ordenados por nombre: `[{codigo, nombre, rut, vigente, servicios: [{servicio, habilitado}]}]` |
| `GET /bancos/{codigo}` | Detalle y habilitación por servicio, aunque el banco no esté vigente; 404 `BANCO_NO_ENCONTRADO` si no existe |

**sim-firmas-poderes**

| Método y ruta | Función |
|---|---|
| `POST /poderes/evaluar-firma` | Recibe `{cuenta (1 a 20 dígitos), monto (entero de 1 a 999.999.999.999.999), rutFirmante, firmantesPrevios[] (0 a 20; ausente = [])}`, con los RUT sin puntos, con guion y DV `K` en mayúscula. Devuelve siempre `200 {resultado: SIN_PODERES \| MONTO_EXCEDIDO \| FIRMA_PARCIAL \| FIRMA_COMPLETA, grupo}`, donde `grupo` es un nombre: el grupo que completó la firma (COMPLETA), el grupo pendiente del firmante (PARCIAL, para mostrar "faltan firmas del grupo X") o null en los rechazos. Sin estado: no guarda nada, y la firma duplicada (RN-11) la controla ms-operaciones. Una cuenta sin grupos da `SIN_PODERES`. Campos inválidos → 400 |
| `GET /poderes/cuentas/{cuenta}` | Grupos de la cuenta, vigentes y no vigentes: `[{nombre, tipo, montoLimite, vigente, miembros: [{rut, nombre}]}]`, ordenados por límite y nombre; sin grupos → `[]`. Cuenta no numérica o de más de 20 dígitos → 400 |

**sim-core-cuentas**

| Método y ruta | Función |
|---|---|
| `GET /cuentas?rutTitular=` | Cuentas de una empresa: `[{numero, moneda, saldo, estado}]`, ordenadas por número. RUT sin puntos y con guion (`76123456-0`); otro formato → 400 |
| `POST /cargos` | Recibe `{idOperacion, cuenta, monto}` y devuelve `200 {idOperacion, resultado: OK \| SALDO_INSUFICIENTE \| CUENTA_BLOQUEADA, saldoResultante}`. Idempotente: repetir el mismo cargo devuelve el resultado guardado; con otra cuenta u otro monto → 409 `CARGO_INCONSISTENTE`; tras la reversa → 409 `CARGO_REVERSADO`. Cuenta inexistente → 404 `CUENTA_NO_ENCONTRADA`. La cuenta con `simular_timeout` espera 5 s (más que los 3 s del cliente), responde 504 `TIEMPO_EXCEDIDO` y **no aplica el cargo** |
| `GET /cargos/{idOperacion}` | Estado del cargo, para la conciliación: `{idOperacion, cuenta, monto, estado: APLICADO \| REVERSADO, aplicadoEn, reversadoEn}`; sin cargo aplicado → 404 `CARGO_NO_ENCONTRADO` |
| `POST /cargos/{idOperacion}/reversa` | Reversa idempotente: `REVERSADA` (con el saldo resultante) o `NO_APLICA` si no hubo cargo. Con `NO_APLICA` queda una marca, y un cargo posterior de esa operación se rechaza con 409 `CARGO_REVERSADO`. Si el cargo de la operación sigue en curso, la reversa espera a que termine y lo reversa (cargo y reversa de una misma operación se serializan con un bloqueo de PostgreSQL). No mira el estado de la cuenta |

La OpenAPI de cada servicio la genera springdoc a partir de las anotaciones `@Operation` y se publica en `/v3/api-docs` (con JWT interno); no se versiona un archivo aparte en `docs/openapi`.

Todas las rutas exigen un JWT interno **de usuario**: el simulador representa un sistema externo y no valida pertenencia ni funcionalidades (RN-02 se valida en el BFF y en ms-operaciones). Los jobs sin usuario (cargo programado y conciliación) necesitarán habilitar el token de servicio en sus rutas, con un ADR, cuando se implementen.

#### Algoritmo de evaluación de firma (sim-firmas-poderes)

```
entrada: cuenta, monto, rutFirmante, firmantesPrevios[]
G  = grupos vigentes de la cuenta
Gf = { g ∈ G | rutFirmante ∈ miembros(g) }
si Gf = ∅                              → SIN_PODERES
si ∀ g ∈ Gf: limite(g) < monto         → MONTO_EXCEDIDO
F  = firmantesPrevios ∪ { rutFirmante }
completos = { g ∈ G | limite(g) ≥ monto ∧
              ( tipo(g)=INDIVIDUAL ∧ miembros(g) ∩ F ≠ ∅
              ∨ tipo(g)=CONJUNTO   ∧ miembros(g) ⊆ F ) }
si completos ≠ ∅ → FIRMA_COMPLETA (grupo = el de menor límite que cubra el monto)
si no            → FIRMA_PARCIAL  (grupo = el de menor límite de { g ∈ Gf | limite(g) ≥ monto }: el pendiente)
desempate: a igual límite, el primero por nombre
```

#### Secuencia de liberación con fecha de curse = hoy

```mermaid
sequenceDiagram
    actor U as Usuario
    participant FE as frontend
    participant BFF as bff
    participant USR as ms-usuarios
    participant OPE as ms-operaciones
    participant CORE as sim-core-cuentas
    U->>FE: Selecciona operaciones y confirma
    FE->>BFF: POST /api/v1/operaciones/liberaciones
    BFF->>BFF: ¿Funcionalidad LIBERAR?
    BFF->>OPE: POST /operaciones/liberaciones (JWT interno, timeout 20 s)
    loop por cada operación, mientras no se agote el plazo de 8 s
        OPE->>OPE: estado FIRMADA, cargo SIN_CARGO y hora < 16:00
        OPE->>OPE: estadoCargo = EN_PROCESO
        OPE->>CORE: POST /cargos (timeout 3 s)
        alt OK
            OPE->>OPE: LIBERADA / APLICADO
        else SALDO_INSUFICIENTE o CUENTA_BLOQUEADA
            OPE->>OPE: RECHAZADA / RECHAZADO
        else Timeout u otra respuesta incierta
            OPE->>CORE: POST /cargos/{id}/reversa
            OPE->>OPE: RECHAZADA / REVERSADO (TIMEOUT_CORE)
        end
    end
    OPE-->>BFF: resultados por operación
    BFF-->>FE: 200 + resumen
```

### **2.3. Descripción de alto nivel del proyecto y estructura de ficheros**

Monorepo con un directorio por componente desplegable:

```
AI4Devs-finalproject/
├── frontend/                      # Angular 20
│   └── src/app/
│       ├── core/                  # auth, interceptores, guards por funcionalidad, layout
│       ├── shared/                # componentes, pipes (rut, monto), validadores
│       └── features/
│           ├── auth/              # login (sin selector de empresa: HU-02 mínima)
│           ├── inicio/            # página tras el login, menú perfilado
│           ├── registro/
│           ├── firma/             # HU-04
│           ├── liberacion/        # HU-05
│           ├── consulta/          # listado, detalle, anulación (HU-06/07)
│           ├── estado/            # estado de los servicios (requiere sesión)
│           ├── en-construccion/   # página temporal de la entrega 2; ya ninguna ruta la usa
│           └── token-virtual/     # HU-10
│   └── e2e/                       # Playwright (local)
├── bff/                           # Node 22 + Express + TypeScript
│   └── src/
│       ├── routes/                # /api/v1/auth, /sesion, /operaciones, /catalogos, /token-virtual, /salud
│       ├── middlewares/           # sesión y autorización, correlation-id, errores (el TOTP se valida en la ruta de la firma, HU-04)
│       ├── seguridad/             # cookie de sesión y JWT interno
│       ├── domain/                # Rut, reloj inyectable, tipos de sesión
│       ├── clients/               # clientes HTTP a cada microservicio
│       └── config/
├── services/
│   ├── pom.xml                    # parent Maven + mvnw
│   ├── Dockerfile                 # imagen común (--build-arg SERVICIO)
│   ├── tav-comun/                 # librería: JWT interno + errores RFC 7807 (ADR-0003)
│   ├── ms-usuarios/
│   ├── ms-operaciones/
│   ├── ms-feriados/
│   ├── ms-bancos/
│   ├── sim-firmas-poderes/
│   └── sim-core-cuentas/
│       └── src/main/java/cl/bancoaustral/tav/<servicio>/
│           ├── domain/            # entidades, value objects (Rut, Monto), reglas
│           ├── application/       # casos de uso y puertos (in/out)
│           └── infrastructure/
│               ├── web/           # controladores REST, DTOs, manejo de errores
│               ├── persistence/   # adaptadores JPA y JDBC (JdbcTemplate en ms-operaciones, ADR-0005)
│               ├── client/        # adaptadores REST a otros servicios
│               └── scheduling/    # jobs (solo ms-operaciones: caducidad, HU-08)
│       └── src/main/resources/db/{migration,seed}/   # Flyway
├── db/init/                       # 01-schemas.sh: schema y usuario por servicio
├── scripts/                       # generar-env.sh (variables locales de desarrollo) — ADR-0002
├── docs/                          # adr/, specs/ (SDD por HU) y capturas/ (§1.3); la OpenAPI la genera springdoc
├── docker-compose.yml
├── docker-compose.dev.yml
├── .github/workflows/ci.yml
├── .claude/                       # harness: skills, agentes y hooks de Claude Code
├── CLAUDE.md                      # reglas para agentes (más uno por capa)
├── .env.example
├── readme.md
└── prompts.md
```

- Cada microservicio sigue la **arquitectura hexagonal**: `domain` no importa nada de Spring; `application` orquesta casos de uso a través de puertos; `infrastructure` implementa los adaptadores.
- El frontend se organiza **por funcionalidad** (*feature folders*) con carga diferida (*lazy loading*) de rutas protegidas por *guards* de funcionalidad.

### **2.4. Infraestructura y despliegue**

El proyecto se despliega **solo en local** con Docker Compose.

```mermaid
flowchart LR
    subgraph Host["Máquina local (Docker Engine)"]
        direction LR
        P4200(("localhost:4200"))
        subgraph net["red interna tav-net"]
            NG[frontend / nginx :80]
            BFF[bff :3000]
            USR[ms-usuarios :8081]
            OPE[ms-operaciones :8082]
            FER[ms-feriados :8083]
            BAN[ms-bancos :8084]
            POD[sim-firmas-poderes :8085]
            CORE[sim-core-cuentas :8086]
            PG[(postgres :5432<br/>volumen pgdata)]
        end
        P4200 --> NG --> BFF
        BFF --> USR & OPE & FER & BAN & CORE
        OPE --> FER & BAN & POD & CORE
        USR & OPE & FER & BAN & POD & CORE --> PG
    end
```

- **Imágenes:**
  - Microservicios: un único `services/Dockerfile` *multi-stage* (Maven 3.9.16 + JDK 25 para compilar, `eclipse-temurin:25.0.5.1_2-jre-alpine` para ejecutar, usuario no root, `-XX:MaxRAMPercentage=75`).
  - BFF: `node:22.24.0-alpine`, usuario no root.
  - Frontend: build de Angular servido por `nginx:1.31.11-alpine`, con cabeceras de seguridad (CSP, `frame-ancestors 'none'`, `nosniff`).
  - Versiones de imágenes fijadas para que el build sea reproducible.
- **Orden de arranque:** `depends_on` con `condition: service_healthy`. Postgres se comprueba con `pg_isready` por TCP (solo pasa después de `db/init`), cada Spring Boot con `/actuator/health`, el BFF con `/api/v1/salud/vivo` y nginx con `/nginx-salud`.
- **Configuración:** variables en `.env` (no versionado; se versiona `.env.example`) y perfiles Spring `local`, `demo` y `test`.
- **Red:** solo el frontend publica un puerto en el host. El resto de servicios solo es accesible dentro de la red `tav-net`.
- **Persistencia:** volumen `pgdata`. `docker compose down -v` reinicia los datos y las semillas se vuelven a cargar.
- **Procesos programados:** ms-operaciones corre la caducidad a las 23:30 de Chile (`tav.caducidad.cron`, por defecto `0 30 23 * * *`, zona `America/Santiago`; `tav.jobs.habilitados=false` apaga todos los jobs del servicio). ShedLock guarda el bloqueo en `operaciones.shedlock` con la hora de la base, así que con varias réplicas corre una sola vez. La lectura de candidatas tiene su propio `statement_timeout` (`tav.caducidad.timeout-candidatas`, 10 s), porque recorre todas las fechas hasta hoy.
- **Demo de la caducidad sin esperar a las 23:30:** `docker-compose.yml` no cambia el cron. Para verla, se levanta una instancia extra de ms-operaciones con el cron cada minuto; la del compose sigue a las 23:30 y ShedLock evita que corran a la vez:
  ```bash
  docker compose run -d --rm --no-deps -e TAV_CADUCIDAD_CRON='0 * * * * *' --name tav-caducidad-demo ms-operaciones
  docker logs -f tav-caducidad-demo   # "Caducidad terminada: N caducadas, ..." al minuto siguiente
  docker stop tav-caducidad-demo && docker compose down -v && docker compose up -d   # restaura la semilla
  ```
  Caduca las operaciones de hoy de la semilla aunque sean antes de las 16:00, que en producción todavía se podrían firmar o liberar: sirve solo para la demo.
- **Integración continua (GitHub Actions):** en cada pull request y en cada push a las ramas de entrega (`feature/entrega-2-marco-bello` y `final-project-marco-bello`):
  1. Build, tests unitarios y de integración (Testcontainers) de cada servicio (matriz por servicio).
  2. Lint, tests y build del BFF y del frontend.
  3. Build de las imágenes Docker.

  El E2E (Playwright) se ejecuta en local con el stack levantado (recorte, ADR-0001).

  No hay despliegue continuo: el despliegue es local.

### **2.5. Seguridad**

| Práctica | Detalle |
|---|---|
| **Contraseñas** | Hash bcrypt (coste 12). Ante un RUT inexistente se compara contra un hash ficticio, para que el tiempo de respuesta no revele qué RUT existen, y el error es siempre el mismo genérico (`CREDENCIALES_INVALIDAS`). El bloqueo por intentos queda fuera por el recorte de ADR-0001. |
| **Sesión** | El BFF emite un JWT firmado (HS256, `iss`/`aud` `tav-portal`) en la cookie `TAV_SESSION` (`HttpOnly`, `SameSite=Strict`, `Path=/` y `Secure` según `COOKIE_SECURE`). Ventana deslizante de 15 min de inactividad, con un tope absoluto de 8 h desde el login. El token nunca se expone a JavaScript. La sesión no tiene estado: el logout borra la cookie, pero no la revoca, y los cambios de permisos se aplican en el siguiente login (riesgo aceptado en la spec de HU-01). |
| **CSRF** | `SameSite=Strict` en la cookie de sesión. El token *double-submit* (`X-XSRF-TOKEN`) queda fuera por el recorte de ADR-0001. |
| **Segundo factor** | TOTP RFC 6238 (6 dígitos, 30 s, ventana ±1), exigido solo para firmar. La semilla se guarda cifrada con AES-256-GCM. **Antirreplay:** se guarda el último paso usado y un código no se acepta dos veces. Sin bloqueo por intentos (recorte de ADR-0001). Construido en ms-usuarios (HU-10) y exigido por el BFF al firmar (HU-04): se valida después de la autorización y del lote, así que una solicitud inválida no gasta el código. |
| **Autorización por capas** | El BFF valida la funcionalidad de la empresa activa y `ms-operaciones` la **vuelve a validar** con el contexto del JWT interno. Firmar exige además ser APODERADO en la empresa (HU-04, en el BFF y en ms-operaciones). Nunca se confía en el frontend. |
| **Comunicación interna** | El BFF propaga un **JWT interno** (HS256, `iss=tav-bff`, `aud=tav-servicios`, 60 s) con `usuarioId`, `rut`, `empresaId`, `empresaRut` (RUT de la empresa activa), `tipo` y `funcionalidades`. Los microservicios solo aceptan peticiones con ese token válido, mediante la librería común `tav-comun` (ADR-0003); la única excepción es `/actuator/health`. Para `autenticar`, que aún no tiene usuario, se usa un token de servicio (`sub=bff`), que es *fail-closed*: solo lo aceptan las rutas que el servicio declara en `tav.seguridad.jwt-interno.rutas-token-servicio`. Además se rechazan los tokens con una vigencia mayor a 60 s + 5 s. El secreto es distinto del de la sesión. |
| **Aislamiento de red** | Solo nginx se expone al host. Los servicios y la base de datos no son accesibles desde fuera de la red Docker. |
| **Mínimo privilegio en BD** | Un usuario de PostgreSQL por servicio, con permisos solo sobre su schema. |
| **Validación de entradas** | `zod` en el BFF, validación explícita en el servicio (`ValidadorRegistro`, que también rechaza caracteres de control con `VALOR_INVALIDO`) y *value objects* (`Rut`, `Monto`, `FechaCurse`) en el dominio. Consultas parametrizadas (JPA y, en ms-operaciones, `JdbcTemplate` con parámetros `?`; ADR-0005). |
| **Integridad y concurrencia** | Bloqueo optimista (`version`) sobre la operación para evitar dobles firmas o liberaciones concurrentes. Cargos idempotentes por `idOperacion`. |
| **Auditoría** | `historial_estado` guarda cada transición con usuario, fecha y detalle. Logs estructurados con *correlation-id*: el BFF lo guarda en un `AsyncLocalStorage` y lo propaga como `X-Correlation-Id` a cada microservicio. |
| **Datos sensibles** | Sin contraseñas, TOTP ni JWT en los logs. Números de cuenta enmascarados (`****3344`). |
| **Cabeceras HTTP** | `helmet` (CSP, HSTS, `X-Content-Type-Options`, `frame-ancestors 'none'`). Sin CORS: el portal y la API comparten origen detrás de nginx, así que el BFF no emite cabeceras CORS. |
| **Rate limiting** | Fuera de alcance por el recorte de ADR-0001. |
| **Secretos y dependencias** | Secretos solo en `.env` (no versionado), generados con `scripts/generar-env.sh`. Escaneo de dependencias (Dependabot, OWASP) fuera de alcance por el recorte de ADR-0001. |
| **Token virtual** | El endpoint `totp/actual` solo existe con el perfil `demo` y es exclusivo de la simulación: un banco real nunca expondría el código desde el servidor. Solo devuelve el código del propio usuario, apoderado en la empresa activa (BFF y ms-usuarios lo validan). La semilla se cifra con AES-256-GCM usando el id del usuario como dato asociado, así que copiada a otro usuario no sirve. La respuesta lleva `Cache-Control: no-store` y el código nunca se registra en los logs. |

### **2.6. Tests**

Estrategia en pirámide, con el foco en las reglas de negocio.

| Nivel | Herramientas | Qué cubre |
|---|---|---|
| Unitarios de dominio | JUnit 5, AssertJ, Mockito | Reglas puras sin Spring. Reloj inyectable (`Clock`) para horarios. |
| Integración | Spring Boot Test, Testcontainers (PostgreSQL), WireMock | Controladores, persistencia, migraciones y clientes REST con dependencias simuladas. |
| Contrato | WireMock en los tests de integración (sin Spring Cloud Contract ni Pact: recorte de ADR-0001) | Stubs que reproducen el contrato de la §2.2 para `ms-feriados`, `ms-bancos` y `sim-core-cuentas` y `sim-firmas-poderes` (HU-04). |
| BFF | Jest, Supertest | Middlewares de sesión y autorización, validación del TOTP al firmar (HU-04); mapeo de errores. |
| Frontend | Jest, Angular Testing Library | Validadores (RUT, fecha hábil), formularios y bandejas. |
| E2E | Playwright | Flujo completo con usuarios semilla. |

**Casos de prueba destacados**
- **RUT módulo 11:** `76.123.456-0` válido; `76.123.456-1` inválido; dígito verificador `K` en mayúscula o minúscula.
- **Evaluación de firma:**
  - Bruno (individual, $50M) firma $10M → `FIRMA_COMPLETA`.
  - Elena (límite $5M) firma $10M → `MONTO_EXCEDIDO`.
  - Felipe → `SIN_PODERES`.
  - Carla firma $120M → `FIRMA_PARCIAL` (grupo pendiente "Directorio"); después firma Diego → `FIRMA_COMPLETA` (grupo "Directorio").
- **Firma duplicada:** Carla firma dos veces la misma operación → `FIRMA_DUPLICADA` y el estado no cambia.
- **Lote mixto:** 3 operaciones (una completa, una parcial, una rechazada) → 3 resultados independientes. La rechazada mantiene su estado.
- **Corte horario:** con `Clock` fijo a las 15:59 se libera; a las 16:00 se rechaza con `CORTE_HORARIO`; una operación futura se libera a las 22:00.
- **Core:**
  - Cuenta `0011223345` → `SALDO_INSUFICIENTE`.
  - Cuenta `0011223346` → `CUENTA_BLOQUEADA`.
  - Cuenta `0011223347` → timeout, verificando que se invoca la reversa y que **no** hay reintento.
- **Jobs:**
  - Caducidad (HU-08): matriz estado × cargo × fecha (ayer, hoy, mañana); a las 23:30 de Chile en verano (02:30 UTC) y en invierno (03:30 UTC), y las 23:30 repetidas del cambio de hora de abril sin efecto (idempotencia); con el bloqueo de ShedLock tomado no corre; un timeout de la base en una operación no detiene a las demás; una anulación concurrente gana y la caducidad la omite, y si la caducidad gana, la anulación responde 409 "La operación está Caducada y no se puede anular".
  - El cargo programado a las 08:00 procesaría solo las operaciones LIBERADAS con cargo PENDIENTE (HU-09, no construida).
- **Fecha de curse:** sábado, feriado (18/09) y hoy + 16 → error. Hoy + 15 hábil → OK.
- **Seguridad:**
  - Delegado intentando firmar → 403.
  - Usuario sin `LIBERAR` → 403.
  - Reutilizar el mismo TOTP → `TOTP_INVALIDO`.
- **Anulación (HU-07):** matriz estado × cargo (solo REGISTRADA, FIRMA_PARCIAL y FIRMADA con `SIN_CARGO`); fecha de ayer → 409 "La fecha de curse ya pasó"; a las 16:00 y a las 23:59 se anula; anular durante el cargo en el core → 409 y la liberación termina; si la anulación gana, la liberación y la firma posteriores responden `ESTADO_INVALIDO` sin llamar al core ni crear la firma; dos anulaciones a la vez → una 200 y una 409, con un solo evento.
- **E2E (Playwright, 10 tests en `frontend/e2e/`):**
  - login: menú perfilado y cierre de sesión, credenciales incorrectas y Elena multiempresa;
  - registro: el caso feliz, las validaciones en línea y el formulario a 360 px;
  - token virtual de Carla;
  - firma conjunta de Carla y Diego ($120M, grupo Directorio);
  - flujo completo registro → firma → liberación. En día hábil antes de las 15:50 la fecha de curse es hoy: LIBERADA con el cargo aplicado y el saldo baja $120M. En otro momento: LIBERADA con el cargo programado y el saldo sin cambios;
  - anulación desde el detalle (HU-07).

---

## 3. Modelo de Datos

### **3.1. Diagrama del modelo de datos:**

Cada servicio es dueño de su schema. Las líneas punteadas del final indican **referencias lógicas** entre servicios (por identificador, sin FK física).

**Schema `usuarios` (ms-usuarios)**

```mermaid
erDiagram
    USUARIO ||--o{ USUARIO_EMPRESA : "pertenece a"
    EMPRESA ||--o{ USUARIO_EMPRESA : "tiene"
    USUARIO_EMPRESA ||--o{ USUARIO_EMPRESA_FUNCIONALIDAD : "tiene"
    FUNCIONALIDAD ||--o{ USUARIO_EMPRESA_FUNCIONALIDAD : "asignada en"

    USUARIO {
        uuid id PK
        varchar rut UK "NOT NULL, formato 12345678-5"
        varchar nombre "NOT NULL"
        varchar email "NOT NULL"
        varchar password_hash "NOT NULL, bcrypt"
        bytea totp_secreto_cifrado "AES-GCM, NULL sin token"
        bigint totp_ultimo_paso "NULL, antirreplay"
        smallint intentos_fallidos "NOT NULL DEFAULT 0"
        timestamptz bloqueado_hasta "NULL"
        boolean activo "NOT NULL DEFAULT true"
        timestamptz creado_en "NOT NULL"
    }
    EMPRESA {
        uuid id PK
        varchar rut UK "NOT NULL"
        varchar razon_social "NOT NULL"
        boolean activa "NOT NULL DEFAULT true"
    }
    USUARIO_EMPRESA {
        uuid id PK
        uuid usuario_id FK "NOT NULL"
        uuid empresa_id FK "NOT NULL"
        varchar tipo "NOT NULL, DELEGADO o APODERADO"
        boolean activo "NOT NULL DEFAULT true"
    }
    FUNCIONALIDAD {
        varchar codigo PK "REGISTRAR, FIRMAR, LIBERAR, ANULAR, CONSULTAR"
        varchar descripcion "NOT NULL"
    }
    USUARIO_EMPRESA_FUNCIONALIDAD {
        uuid usuario_empresa_id PK, FK
        varchar funcionalidad_codigo PK, FK
    }
```

**Schema `operaciones` (ms-operaciones)**

```mermaid
erDiagram
    OPERACION ||--o{ FIRMA : "recibe"
    OPERACION ||--|{ HISTORIAL_ESTADO : "registra"

    OPERACION {
        uuid id PK
        bigint numero UK "NOT NULL, identity, visible al usuario"
        uuid empresa_id "NOT NULL, ref. lógica usuarios.empresa"
        varchar rut_empresa "NOT NULL"
        varchar cuenta_cargo "NOT NULL"
        varchar rut_beneficiario "NOT NULL, módulo 11"
        varchar nombre_beneficiario "NOT NULL"
        varchar banco_abono_codigo "NOT NULL, ref. lógica bancos.banco"
        varchar banco_abono_nombre "NOT NULL, copia al registrar"
        varchar cuenta_abono "NOT NULL"
        numeric monto "NOT NULL, CHECK monto >= 1"
        char moneda "NOT NULL DEFAULT CLP"
        date fecha_curse "NOT NULL"
        varchar glosa "NULL"
        varchar estado "NOT NULL"
        varchar estado_cargo "NOT NULL DEFAULT SIN_CARGO"
        varchar grupo_firma_completa "NULL"
        varchar motivo_rechazo "NULL"
        uuid usuario_registro_id "NOT NULL"
        uuid usuario_liberacion_id "NULL"
        timestamptz liberada_en "NULL"
        timestamptz creado_en "NOT NULL"
        timestamptz actualizado_en "NOT NULL"
        integer version "NOT NULL, bloqueo optimista"
    }
    FIRMA {
        uuid id PK
        uuid operacion_id FK "NOT NULL"
        uuid usuario_id "NOT NULL, ref. lógica usuarios.usuario"
        varchar rut_firmante "NOT NULL"
        varchar resultado "NOT NULL, PARCIAL o COMPLETA"
        varchar grupo_completado "NULL"
        timestamptz firmado_en "NOT NULL"
    }
    HISTORIAL_ESTADO {
        uuid id PK
        uuid operacion_id FK "NOT NULL"
        varchar estado_anterior "NULL"
        varchar estado_nuevo "NOT NULL"
        varchar evento "NOT NULL"
        uuid usuario_id "NULL si es un job"
        varchar detalle "NULL"
        timestamptz ocurrido_en "NOT NULL"
    }
    SHEDLOCK {
        varchar name PK "nombre del job"
        timestamp lock_until "NOT NULL, UTC"
        timestamp locked_at "NOT NULL, UTC"
        varchar locked_by "NOT NULL"
    }
```

**Schemas `feriados` (ms-feriados) y `bancos` (ms-bancos)**

```mermaid
erDiagram
    BANCO ||--o{ BANCO_SERVICIO : "participa en"

    FERIADO {
        date fecha PK
        varchar descripcion "NOT NULL"
        varchar tipo "NOT NULL, CIVIL, RELIGIOSO o BANCARIO"
        boolean irrenunciable "NOT NULL DEFAULT false"
    }
    BANCO {
        varchar codigo PK "3 dígitos"
        varchar nombre "NOT NULL"
        varchar rut UK "NOT NULL"
        boolean vigente "NOT NULL DEFAULT true"
    }
    BANCO_SERVICIO {
        varchar banco_codigo PK, FK
        varchar servicio PK "LBTR, TEF"
        boolean habilitado "NOT NULL DEFAULT true"
    }
```

**Schemas `poderes` (sim-firmas-poderes) y `core` (sim-core-cuentas)**

> Los dos schemas están implementados: `core` en HU-12a y `poderes` en HU-12b.

```mermaid
erDiagram
    GRUPO_PODER ||--|{ GRUPO_MIEMBRO : "integrado por"
    CUENTA ||--o{ MOVIMIENTO : "registra"

    GRUPO_PODER {
        uuid id PK
        varchar cuenta "NOT NULL"
        varchar rut_empresa "NOT NULL"
        varchar nombre "NOT NULL"
        varchar tipo "NOT NULL, INDIVIDUAL o CONJUNTO"
        numeric monto_limite "NOT NULL, CHECK > 0"
        boolean vigente "NOT NULL DEFAULT true"
    }
    GRUPO_MIEMBRO {
        uuid grupo_id PK, FK
        varchar rut_apoderado PK
        varchar nombre "NOT NULL"
    }
    CUENTA {
        varchar numero PK
        varchar rut_titular "NOT NULL"
        char moneda "NOT NULL DEFAULT CLP"
        numeric saldo "NOT NULL, CHECK saldo >= 0"
        varchar estado "NOT NULL, ACTIVA o BLOQUEADA"
        boolean simular_timeout "NOT NULL DEFAULT false"
        integer version "NOT NULL"
    }
    MOVIMIENTO {
        uuid id PK
        varchar cuenta_numero FK "NOT NULL"
        uuid id_operacion "NOT NULL"
        varchar tipo "NOT NULL, CARGO o REVERSA"
        numeric monto "NOT NULL"
        numeric saldo_resultante "NOT NULL"
        timestamptz creado_en "NOT NULL"
    }
    REVERSA_SIN_CARGO {
        uuid id_operacion PK
        timestamptz creado_en "NOT NULL"
    }
```

**Referencias lógicas entre servicios**

```mermaid
flowchart LR
    OP[operaciones.operacion] -. empresa_id .-> EM[usuarios.empresa]
    OP -. usuario_registro_id / usuario_liberacion_id .-> US[usuarios.usuario]
    OP -. banco_abono_codigo .-> BA[bancos.banco]
    OP -. cuenta_cargo .-> CU[core.cuenta]
    OP -. fecha_curse valida contra .-> FE[feriados.feriado]
    GP[poderes.grupo_poder] -. cuenta .-> CU
    GM[poderes.grupo_miembro] -. rut_apoderado .-> US
    MV[core.movimiento] -. id_operacion .-> OP
```

### **3.2. Descripción de entidades principales:**

#### `usuarios.usuario`
Persona que accede al portal.

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| id | `uuid` | PK | Identificador |
| rut | `varchar(12)` | NOT NULL, UNIQUE | RUT normalizado sin puntos (`12345678-5`); usado para el login |
| nombre | `varchar(120)` | NOT NULL | Nombre completo |
| email | `varchar(160)` | NOT NULL | Correo |
| password_hash | `varchar(72)` | NOT NULL | Hash bcrypt |
| totp_secreto_cifrado | `bytea` | NULL | Semilla TOTP cifrada con AES-256-GCM (IV de 12 bytes + texto cifrado + tag de 16 bytes; el id del usuario va como dato asociado). No viene en la semilla SQL porque `TOTP_CIPHER_KEY` es aleatoria en cada instalación: ms-usuarios la genera al arrancar con `local` o `demo` para los apoderados (HU-10). NULL para quien no tiene token (Ana) |
| totp_ultimo_paso | `bigint` | NULL | Último paso TOTP aceptado (antirreplay) |
| intentos_fallidos | `smallint` | NOT NULL, DEFAULT 0 | Contador de intentos (sin uso: el bloqueo por intentos es un recorte de ADR-0001) |
| bloqueado_hasta | `timestamptz` | NULL | Fin del bloqueo temporal (sin uso, por el mismo recorte) |
| activo | `boolean` | NOT NULL, DEFAULT true | Usuario habilitado |
| creado_en | `timestamptz` | NOT NULL, DEFAULT now() | Auditoría |

#### `usuarios.empresa`

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| id | `uuid` | PK | Identificador |
| rut | `varchar(12)` | NOT NULL, UNIQUE | RUT de la empresa |
| razon_social | `varchar(160)` | NOT NULL | Nombre legal |
| activa | `boolean` | NOT NULL, DEFAULT true | Empresa habilitada |

#### `usuarios.usuario_empresa`
Relación N:M entre usuario y empresa, con el **tipo** del usuario en esa empresa.

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| id | `uuid` | PK | Identificador |
| usuario_id | `uuid` | FK → usuario.id, NOT NULL | Usuario |
| empresa_id | `uuid` | FK → empresa.id, NOT NULL | Empresa |
| tipo | `varchar(10)` | NOT NULL, CHECK IN ('DELEGADO','APODERADO') | Tipo en esa empresa |
| activo | `boolean` | NOT NULL, DEFAULT true | Relación vigente |

Restricción: `UNIQUE (usuario_id, empresa_id)`.

#### `usuarios.funcionalidad` y `usuarios.usuario_empresa_funcionalidad`
Catálogo de permisos (`REGISTRAR`, `FIRMAR`, `LIBERAR`, `ANULAR`, `CONSULTAR`) y su asignación N:M a cada usuario en cada empresa.
- PK compuesta `(usuario_empresa_id, funcionalidad_codigo)`.
- FK a `usuario_empresa(id)` con `ON DELETE CASCADE` y a `funcionalidad(codigo)`.
- Regla de aplicación: `FIRMAR` solo se puede asignar si `tipo = 'APODERADO'`. Se valida en el servicio y con un trigger.

#### `operaciones.operacion`
Transferencia de alto valor. Agregado raíz del dominio.

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| id | `uuid` | PK | Identificador interno |
| numero | `bigint` | NOT NULL, UNIQUE, `GENERATED ALWAYS AS IDENTITY (START WITH 1000)` | Número visible para el usuario |
| empresa_id | `uuid` | NOT NULL, índice | Empresa dueña (ref. lógica) |
| rut_empresa | `varchar(12)` | NOT NULL | Copia para auditoría y para consultar poderes |
| cuenta_cargo | `varchar(20)` | NOT NULL | Cuenta corriente de origen |
| rut_beneficiario | `varchar(12)` | NOT NULL | RUT validado con módulo 11 |
| nombre_beneficiario | `varchar(120)` | NOT NULL | Nombre del beneficiario |
| banco_abono_codigo | `varchar(3)` | NOT NULL | Banco destino (ref. lógica a ms-bancos) |
| banco_abono_nombre | `varchar(120)` | NOT NULL | Nombre del banco al registrar (HU-03): la consulta no depende de ms-bancos |
| cuenta_abono | `varchar(20)` | NOT NULL | Cuenta destino |
| monto | `numeric(15,0)` | NOT NULL, CHECK (monto >= 1) | Monto en CLP |
| moneda | `char(3)` | NOT NULL, DEFAULT 'CLP' | Moneda |
| fecha_curse | `date` | NOT NULL, índice | Fecha de ejecución |
| glosa | `varchar(100)` | NULL | Descripción libre |
| estado | `varchar(15)` | NOT NULL, CHECK IN ('REGISTRADA','FIRMA_PARCIAL','FIRMADA','LIBERADA','RECHAZADA','ANULADA','CADUCADA') | Estado de negocio |
| estado_cargo | `varchar(12)` | NOT NULL, DEFAULT 'SIN_CARGO', CHECK IN ('SIN_CARGO','PENDIENTE','EN_PROCESO','APLICADO','RECHAZADO','REVERSADO') | Estado del cargo en el core |
| grupo_firma_completa | `varchar(80)` | NULL | Grupo que completó la firma |
| motivo_rechazo | `varchar(30)` | NULL | `SALDO_INSUFICIENTE`, `CUENTA_BLOQUEADA` o `TIMEOUT_CORE` |
| usuario_registro_id | `uuid` | NOT NULL | Quién registró |
| usuario_liberacion_id | `uuid` | NULL | Quién liberó |
| liberada_en | `timestamptz` | NULL | Momento de la liberación |
| creado_en / actualizado_en | `timestamptz` | NOT NULL | Auditoría |
| version | `integer` | NOT NULL, DEFAULT 0 | Bloqueo optimista (`@Version`) |

Índices: `(empresa_id, estado)` para las bandejas, `(fecha_curse, estado)` para los jobs y `(estado_cargo)` para la conciliación (parcial: solo `PENDIENTE` y `EN_PROCESO`).

> **Estado de implementación:** existen `operacion` (V2) e `historial_estado` (V3) desde HU-03, y `firma` (V4) desde HU-04, con la semilla de demo `V1000__semilla_operaciones.sql` (4 operaciones para la firma). HU-05 agregó la semilla `V1001__semilla_liberacion.sql` (4 operaciones FIRMADAS, una por cuenta de escenario del core) y usa las columnas de liberación de `operacion` que ya existían. HU-08 agregó `shedlock` (V5).

#### `operaciones.firma`
Firma **aceptada** de un apoderado sobre una operación. Las firmas rechazadas no se guardan aquí; quedan en `historial_estado` como evento `FIRMA_RECHAZADA`.

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| id | `uuid` | PK | Identificador |
| operacion_id | `uuid` | FK → operacion.id, NOT NULL | Operación |
| usuario_id | `uuid` | NOT NULL | Firmante (ref. lógica) |
| rut_firmante | `varchar(12)` | NOT NULL | RUT enviado a sim-firmas-poderes |
| resultado | `varchar(8)` | NOT NULL, CHECK IN ('PARCIAL','COMPLETA') | Efecto de la firma |
| grupo_completado | `varchar(80)` | NULL | Grupo completado (si aplica) |
| firmado_en | `timestamptz` | NOT NULL | Momento de la firma |

Restricciones: `UNIQUE (operacion_id, usuario_id)`, que respalda la regla RN-11, y `CHECK` de que `grupo_completado` va solo en las firmas `COMPLETA`.

#### `operaciones.historial_estado`
Bitácora inmutable de eventos de la operación. Relación 1:N con `operacion`.

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| id | `uuid` | PK | Identificador |
| operacion_id | `uuid` | FK → operacion.id, NOT NULL, índice | Operación |
| estado_anterior | `varchar(15)` | NULL | NULL en el registro |
| estado_nuevo | `varchar(15)` | NOT NULL | Estado resultante |
| evento | `varchar(30)` | NOT NULL | `REGISTRO`, `FIRMA`, `FIRMA_RECHAZADA`, `LIBERACION`, `CARGO_PROGRAMADO` (reservado para HU-09: hoy no se emite), `RECHAZO_CORE`, `ANULACION`, `CADUCIDAD` |
| usuario_id | `uuid` | NULL | NULL si lo genera un job |
| detalle | `varchar(255)` | NULL | Motivo o código de error (`CARGO_NO_EJECUTADO` en la caducidad de una LIBERADA con el cargo pendiente) |
| ocurrido_en | `timestamptz` | NOT NULL | Momento |

#### `operaciones.shedlock`
Bloqueo de los jobs entre instancias (ShedLock, HU-08). Una fila por job (`caducidad`); solo la escribe ShedLock. Columnas sin zona porque ShedLock, con la hora de la base, escribe y compara `timezone('utc', CURRENT_TIMESTAMP)` (DDL estándar de ShedLock para PostgreSQL).

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| name | `varchar(64)` | PK | Nombre del job |
| lock_until | `timestamp` | NOT NULL | Hasta cuándo está tomado (UTC) |
| locked_at | `timestamp` | NOT NULL | Cuándo se tomó (UTC) |
| locked_by | `varchar(255)` | NOT NULL | Instancia que lo tomó |

#### `feriados.feriado`

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| fecha | `date` | PK | Día feriado |
| descripcion | `varchar(120)` | NOT NULL | Ej.: "Fiestas Patrias" |
| tipo | `varchar(10)` | NOT NULL, CHECK IN ('CIVIL','RELIGIOSO','BANCARIO') | Clasificación. `BANCARIO`: el 31 de diciembre, que no es feriado legal pero no tiene LBTR |
| irrenunciable | `boolean` | NOT NULL, DEFAULT false | Feriado irrenunciable |

#### `bancos.banco` y `bancos.banco_servicio`

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| banco.codigo | `varchar(3)` | PK | Código de la institución |
| banco.nombre | `varchar(120)` | NOT NULL | Nombre |
| banco.rut | `varchar(12)` | NOT NULL, UNIQUE | RUT de la institución, normalizado sin puntos |
| banco.vigente | `boolean` | NOT NULL, DEFAULT true | El banco opera en general |
| banco_servicio.banco_codigo | `varchar(3)` | PK, FK → banco.codigo | Banco |
| banco_servicio.servicio | `varchar(10)` | PK, CHECK IN ('LBTR','TEF') | Servicio de pago en que participa |
| banco_servicio.habilitado | `boolean` | NOT NULL, DEFAULT true | Puede operar en ese servicio (por ejemplo, TEF sí y LBTR no). Opera si `vigente` y `habilitado` |

#### `poderes.grupo_poder` y `poderes.grupo_miembro`

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| grupo_poder.id | `uuid` | PK | Identificador |
| grupo_poder.cuenta | `varchar(20)` | NOT NULL, índice | Cuenta cargo sobre la que aplica |
| grupo_poder.rut_empresa | `varchar(12)` | NOT NULL | Empresa |
| grupo_poder.nombre | `varchar(80)` | NOT NULL | Ej.: "Directorio" |
| grupo_poder.tipo | `varchar(10)` | NOT NULL, CHECK IN ('INDIVIDUAL','CONJUNTO') | Modalidad de firma |
| grupo_poder.monto_limite | `numeric(15,0)` | NOT NULL, CHECK > 0 | Monto máximo por operación |
| grupo_poder.vigente | `boolean` | NOT NULL, DEFAULT true | Poder vigente |
| grupo_miembro.grupo_id | `uuid` | PK, FK → grupo_poder.id | Grupo |
| grupo_miembro.rut_apoderado | `varchar(12)` | PK | Apoderado |
| grupo_miembro.nombre | `varchar(120)` | NOT NULL | Nombre del apoderado |

Relación 1:N entre grupo y miembros. Un apoderado puede pertenecer a varios grupos de la misma cuenta.

#### `core.cuenta` y `core.movimiento`

| Atributo | Tipo | Restricciones | Descripción |
|---|---|---|---|
| cuenta.numero | `varchar(20)` | PK | Número de cuenta corriente |
| cuenta.rut_titular | `varchar(12)` | NOT NULL, índice | Empresa titular |
| cuenta.moneda | `char(3)` | NOT NULL, DEFAULT 'CLP' | Moneda |
| cuenta.saldo | `numeric(15,0)` | NOT NULL, CHECK (saldo >= 0) | Saldo disponible |
| cuenta.estado | `varchar(10)` | NOT NULL, CHECK IN ('ACTIVA','BLOQUEADA') | Estado |
| cuenta.simular_timeout | `boolean` | NOT NULL, DEFAULT false | Escenario de prueba: responde más tarde que el timeout del cliente |
| cuenta.version | `integer` | NOT NULL | Bloqueo optimista del saldo |
| movimiento.id | `uuid` | PK | Identificador |
| movimiento.cuenta_numero | `varchar(20)` | FK → cuenta.numero, NOT NULL | Cuenta |
| movimiento.id_operacion | `uuid` | NOT NULL | Operación de origen (clave de idempotencia) |
| movimiento.tipo | `varchar(8)` | NOT NULL, CHECK IN ('CARGO','REVERSA') | Tipo |
| movimiento.monto | `numeric(15,0)` | NOT NULL | Monto |
| movimiento.saldo_resultante | `numeric(15,0)` | NOT NULL | Saldo tras el movimiento |
| movimiento.creado_en | `timestamptz` | NOT NULL | Momento |

Restricción: `UNIQUE (id_operacion, tipo)`, que garantiza la idempotencia de cargos y reversas. El estado del cargo (`APLICADO` o `REVERSADO`) y sus fechas se derivan de los movimientos: no hay columna de estado. Un cargo rechazado (saldo o bloqueo) no deja movimiento. `cuenta.rut_titular` usa el formato del sistema (`76123456-0`). La tabla auxiliar `core.reversa_sin_cargo (id_operacion PK, creado_en)` registra las reversas que llegaron antes que cualquier cargo de la operación, para rechazar un cargo posterior.

---

## 4. Especificación de la API

Se documentan los endpoints implementados de la **API pública del BFF** (la que consume el frontend): el registro (`POST /operaciones`, HU-03), la firma (`POST /operaciones/firmas`, HU-04) y la liberación (`POST /operaciones/liberaciones`, HU-05), que son los tres principales; las bandejas de firma (`GET /operaciones/bandeja-firma`, HU-04) y de liberación (`GET /operaciones/bandeja-liberacion`, HU-05), cada una con la misma autorización que su acción; la consulta (`GET /operaciones` y `GET /operaciones/{id}`, HU-06) y la anulación (`POST /operaciones/{id}/anulacion`, HU-07). Cada uno se corresponde 1:1 con el endpoint homónimo de `ms-operaciones`, al que el BFF añade el contexto de usuario y empresa mediante el JWT interno. Los errores siguen el formato **RFC 7807** (`application/problem+json`) con un `codigo` de negocio.

```yaml
openapi: 3.0.3
info:
  title: Transferencias de Alto Valor - API Portal Empresas (BFF)
  version: 1.0.0
  description: API pública del BFF de Banco Austral para registrar, firmar y liberar transferencias de alto valor (LBTR).
servers:
  - url: http://localhost:4200/api/v1
security:
  - cookieSesion: []
paths:
  /operaciones:
    post:
      summary: Registrar una transferencia de alto valor
      description: >-
        Requiere la funcionalidad REGISTRAR en la empresa activa (HU-03). Orden de validación: funcionalidad (403);
        formato de los campos y rango de la fecha (400, todos los errores juntos); corte de las 16:00 y cuenta abono
        igual a la cargo (422); día hábil (ms-feriados, 400); banco LBTR (ms-bancos, 422); cuenta de la empresa
        (sim-core-cuentas, 422). La empresa y el usuario salen de la sesión: cualquier otro campo del body se
        ignora. No hay control de duplicados. La respuesta lleva Location: /api/v1/operaciones/{id} (HU-06).
        El monto debe ser un número entero; el BFF normaliza las formas JSON equivalentes (120000000.0, 1e3) a
        entero antes de reenviarlo. Nombre y glosa con caracteres de control dan VALOR_INVALIDO. Si el registro
        supera el plazo total de 3 s (dependencias lentas) o la base no responde a tiempo, responde 503
        SERVICIO_NO_DISPONIBLE sin crear la operación.
      operationId: registrarOperacion
      requestBody:
        required: true
        content:
          application/json:
            schema: { $ref: '#/components/schemas/RegistroOperacionRequest' }
            example:
              cuentaCargo: "0011223344"
              rutBeneficiario: "76543210-3"
              nombreBeneficiario: "Servicios Andes SpA"
              bancoAbonoCodigo: "102"
              cuentaAbono: "987654321"
              monto: 120000000
              fechaCurse: "2026-10-27"
              glosa: "Pago proveedor octubre"
      responses:
        '201':
          description: Operación registrada (REGISTRADA, SIN_CARGO). El número es correlativo desde 1000.
          headers:
            Location: { schema: { type: string }, description: '/api/v1/operaciones/{id} (HU-06)' }
          content:
            application/json:
              schema: { $ref: '#/components/schemas/Operacion' }
              example:
                id: "3f6c1d2e-8b7a-4c1e-9a55-2f1d0b6e7a10"
                numero: 1024
                cuentaCargo: "0011223344"
                rutBeneficiario: "76543210-3"
                nombreBeneficiario: "Servicios Andes SpA"
                bancoAbonoCodigo: "102"
                bancoAbonoNombre: "Banco Cordillera"
                cuentaAbono: "987654321"
                monto: 120000000
                fechaCurse: "2026-10-27"
                glosa: "Pago proveedor octubre"
                estado: REGISTRADA
                estadoCargo: SIN_CARGO
                creadoEn: "2026-10-25T10:15:30-03:00"
        '400':
          description: >-
            Error de validación. errores[] trae {campo, codigo} con OBLIGATORIO, VALOR_INVALIDO, LONGITUD_INVALIDA,
            RUT_INVALIDO, MONTO_INVALIDO, FECHA_FUERA_RANGO o FECHA_NO_HABIL. Con un solo error de negocio
            (RUT_INVALIDO, MONTO_INVALIDO, FECHA_FUERA_RANGO, FECHA_NO_HABIL) el codigo principal es ese; si no,
            SOLICITUD_INVALIDA.
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
              example:
                type: https://bancoaustral.cl/errores/fecha-no-habil
                title: Fecha de curse no hábil
                status: 400
                codigo: FECHA_NO_HABIL
                detail: Debe seleccionar una fecha hábil
                errores:
                  - campo: fechaCurse
                    codigo: FECHA_NO_HABIL
        '401': { $ref: '#/components/responses/NoAutenticado' }
        '403': { $ref: '#/components/responses/SinFuncionalidad' }
        '422':
          description: >-
            Regla de negocio incumplida: CORTE_HORARIO (fecha de hoy desde las 16:00 de Chile),
            CUENTA_ABONO_IGUAL_CARGO (banco 101 y la misma cuenta), CUENTA_NO_PERTENECE (cuenta ajena o inexistente)
            o BANCO_NO_PARTICIPA (inexistente, no vigente o sin LBTR). errores[] indica el campo.
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
              example:
                title: Regla de negocio no cumplida
                status: 422
                codigo: CUENTA_NO_PERTENECE
                errores:
                  - campo: cuentaCargo
                    codigo: CUENTA_NO_PERTENECE
        '503':
          description: ms-operaciones, ms-feriados, ms-bancos o sim-core-cuentas no responden (SERVICIO_NO_DISPONIBLE); no se crea la operación
    get:
      summary: Listar las operaciones de la empresa activa
      description: >-
        Requiere CONSULTAR (HU-06). La última registrada primero (número descendente). Filtros opcionales por estado y
        por fecha de curse (desde y/o hasta, ambos incluidos, rango de hasta 366 días); sin filtros se listan todas.
        Los parámetros desconocidos se ignoran; uno repetido es inválido.
      operationId: listarOperaciones
      parameters:
        - { name: estado, in: query, schema: { $ref: '#/components/schemas/EstadoOperacion' } }
        - { name: desde, in: query, schema: { type: string, format: date }, description: Fecha de curse mínima }
        - { name: hasta, in: query, schema: { type: string, format: date }, description: Fecha de curse máxima }
        - { name: pagina, in: query, schema: { type: integer, minimum: 0, default: 0 } }
        - { name: tamano, in: query, schema: { type: integer, minimum: 1, maximum: 50, default: 20 } }
      responses:
        '200':
          description: Página de operaciones (el contenido puede ser una lista vacía)
          content:
            application/json:
              schema: { $ref: '#/components/schemas/PaginaOperaciones' }
        '400':
          description: SOLICITUD_INVALIDA, con errores[] VALOR_INVALIDO o RANGO_INVALIDO (desde posterior a hasta, o más de 366 días)
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
        '401': { $ref: '#/components/responses/NoAutenticado' }
        '403': { $ref: '#/components/responses/SinFuncionalidad' }
        '503':
          description: SERVICIO_NO_DISPONIBLE

  /operaciones/{id}:
    get:
      summary: Detalle de una operación con firmas e historial
      description: >-
        Requiere CONSULTAR (HU-06). El BFF agrega el nombre y el RUT de cada usuario (ms-usuarios); si ms-usuarios no
        responde, el detalle se entrega igual, con nombre y RUT en null (en las firmas, el RUT guardado). El historial
        es la bitácora completa, incluidas las firmas rechazadas. Las cuentas van completas.
      operationId: detalleOperacion
      parameters:
        - { name: id, in: path, required: true, schema: { type: string, format: uuid } }
      responses:
        '200':
          description: Detalle
          content:
            application/json:
              schema: { $ref: '#/components/schemas/OperacionDetalle' }
        '401': { $ref: '#/components/responses/NoAutenticado' }
        '403': { $ref: '#/components/responses/SinFuncionalidad' }
        '404':
          description: OPERACION_NO_ENCONTRADA (no existe, es de otra empresa o el id no es un UUID; no se distinguen)
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
        '503':
          description: SERVICIO_NO_DISPONIBLE (ms-operaciones no responde)

  /operaciones/{id}/anulacion:
    post:
      summary: Anular una operación
      description: >-
        Requiere ANULAR en la empresa activa (HU-07, RN-07); la autorización va antes que el id, así que sin ANULAR
        responde 403 aunque el id no sea un UUID. Sin cuerpo: si llega uno, no se reenvía. Se anula una operación
        REGISTRADA, FIRMA_PARCIAL o FIRMADA, con el cargo SIN_CARGO y la fecha de curse desde hoy en Chile (RN-20), a
        cualquier hora. Deja el evento ANULACION en el historial. Una segunda anulación responde 409.
      operationId: anularOperacion
      parameters:
        - { name: id, in: path, required: true, schema: { type: string, format: uuid } }
      responses:
        '200':
          description: Operación anulada
          content:
            application/json:
              schema: { $ref: '#/components/schemas/Operacion' }
        '401': { $ref: '#/components/responses/NoAutenticado' }
        '403': { $ref: '#/components/responses/SinFuncionalidad' }
        '404':
          description: OPERACION_NO_ENCONTRADA (no existe, es de otra empresa o el id no es un UUID)
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
        '409':
          description: >-
            ESTADO_INVALIDO, con el motivo en detail: "La operación está <Estado> y no se puede anular", "La operación
            tiene un cargo en curso", "La fecha de curse ya pasó" o "La operación cambió; actualice el detalle"
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
        '503':
          description: SERVICIO_NO_DISPONIBLE (ms-operaciones o su base no responden)

  /operaciones/firmas:
    post:
      summary: Firmar un lote de 1 a 10 operaciones
      description: >-
        Requiere la funcionalidad FIRMAR, ser APODERADO en la empresa activa y un TOTP válido. El BFF valida en este
        orden: autorización (403), lote (400 LOTE_INVALIDO), codigoTotp (400 SOLICITUD_INVALIDA) y TOTP (401
        TOTP_INVALIDO); así una solicitud inválida no gasta la clave. Cada operación se evalúa de forma independiente
        contra sim-firmas-poderes; una firma rechazada no altera el estado de la operación y queda en el historial
        como FIRMA_RECHAZADA. codigoError por operación: SIN_PODERES, MONTO_EXCEDIDO, FIRMA_DUPLICADA,
        ESTADO_INVALIDO (también con fecha de curse vencida), CORTE_HORARIO (fecha de hoy desde las 16:00),
        OPERACION_NO_ENCONTRADA (no existe o es de otra empresa) o SERVICIO_NO_DISPONIBLE.
      operationId: firmarOperaciones
      requestBody:
        required: true
        content:
          application/json:
            schema: { $ref: '#/components/schemas/LoteFirmaRequest' }
            example:
              operacionIds:
                - "3f6c1d2e-8b7a-4c1e-9a55-2f1d0b6e7a10"
                - "a1b2c3d4-0000-4000-8000-000000000025"
                - "a1b2c3d4-0000-4000-8000-000000000026"
              codigoTotp: "482913"
      responses:
        '200':
          description: Lote procesado. Revisar el resultado por operación.
          content:
            application/json:
              schema: { $ref: '#/components/schemas/LoteFirmaResponse' }
              example:
                resumen: { total: 3, exitosas: 2, rechazadas: 1 }
                resultados:
                  - operacionId: "3f6c1d2e-8b7a-4c1e-9a55-2f1d0b6e7a10"
                    numero: 1024
                    resultado: FIRMA_COMPLETA
                    estado: FIRMADA
                    grupo: Directorio
                  - operacionId: "a1b2c3d4-0000-4000-8000-000000000025"
                    numero: 1025
                    resultado: FIRMA_PARCIAL
                    estado: FIRMA_PARCIAL
                  - operacionId: "a1b2c3d4-0000-4000-8000-000000000026"
                    numero: 1026
                    resultado: RECHAZADA
                    estado: REGISTRADA
                    codigoError: MONTO_EXCEDIDO
                    mensaje: El monto excede el límite de sus poderes
        '400':
          description: >-
            Lote vacío, con más de 10, con repetidas o con IDs mal formados (LOTE_INVALIDO); codigoTotp ausente o
            que no son 6 dígitos (SOLICITUD_INVALIDA, errores[] con OBLIGATORIO o VALOR_INVALIDO)
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
        '401':
          description: Sesión inválida (NO_AUTENTICADO) o TOTP incorrecto o ya utilizado (TOTP_INVALIDO); este último no cierra la sesión
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
              example:
                title: Clave dinámica inválida
                status: 401
                codigo: TOTP_INVALIDO
        '403': { $ref: '#/components/responses/SinFuncionalidad' }

  /operaciones/bandeja-firma:
    get:
      summary: Bandeja de firma de la empresa activa
      description: >-
        Misma autorización que la firma (FIRMAR y APODERADO en la empresa activa). Devuelve las operaciones
        REGISTRADA y FIRMA_PARCIAL de la empresa que todavía se pueden firmar (fecha de curse no vencida y, si es
        hoy, antes de las 16:00) y que el usuario aún no firmó, ordenadas por fecha de curse y número. No filtra por
        los poderes del usuario: eso lo evalúa sim-firmas-poderes al firmar.
      operationId: bandejaFirma
      responses:
        '200':
          description: Operaciones firmables (puede ser una lista vacía)
          content:
            application/json:
              schema:
                type: array
                items: { $ref: '#/components/schemas/OperacionBandeja' }
        '401': { $ref: '#/components/responses/NoAutenticado' }
        '403': { $ref: '#/components/responses/SinFuncionalidad' }

  /operaciones/liberaciones:
    post:
      summary: Liberar un lote de 1 a 10 operaciones firmadas
      description: |
        Requiere la funcionalidad LIBERAR en la empresa activa (delegado o apoderado). No requiere TOTP (RN-15):
        un codigoTotp u otro campo del cuerpo se ignora. Cada operación se procesa por separado.
        - Fecha de curse = hoy: solo antes de las 16:00 (America/Santiago; desde las 16:00, CORTE_HORARIO); cargo inmediato en el core.
        - Fecha de curse futura: a cualquier hora; queda LIBERADA con cargo PENDIENTE. El cargo de las 08:00 del día de curse es HU-09 (ADR-0001) y no se ejecuta en esta entrega.
        - Fecha de curse vencida, estado distinto de FIRMADA o cargo en curso: ESTADO_INVALIDO.
        - Timeout del core (o una respuesta que no confirma el resultado): se instruye la reversa y la operación queda RECHAZADA / TIMEOUT_CORE con el cargo REVERSADO, sin reintento. Si la reversa falla, el cargo queda EN_PROCESO (conciliación futura).
        - Plazo del lote: 8 s. Las operaciones que no alcanzan a procesarse responden SERVICIO_NO_DISPONIBLE y siguen FIRMADAS.
      operationId: liberarOperaciones
      requestBody:
        required: true
        content:
          application/json:
            schema: { $ref: '#/components/schemas/LoteLiberacionRequest' }
            example:
              operacionIds:
                - "3f6c1d2e-8b7a-4c1e-9a55-2f1d0b6e7a10"
                - "a1b2c3d4-0000-4000-8000-000000000030"
                - "a1b2c3d4-0000-4000-8000-000000000031"
      responses:
        '200':
          description: Lote procesado. Revisar el resultado por operación.
          content:
            application/json:
              schema: { $ref: '#/components/schemas/LoteLiberacionResponse' }
              example:
                resumen: { total: 3, exitosas: 2, rechazadas: 1 }
                resultados:
                  - operacionId: "3f6c1d2e-8b7a-4c1e-9a55-2f1d0b6e7a10"
                    numero: 1024
                    resultado: LIBERADA
                    estado: LIBERADA
                    estadoCargo: APLICADO
                    fechaCurse: "2026-12-14"
                    codigoError: null
                    mensaje: null
                  - operacionId: "a1b2c3d4-0000-4000-8000-000000000030"
                    numero: 1030
                    resultado: LIBERADA
                    estado: LIBERADA
                    estadoCargo: PENDIENTE
                    fechaCurse: "2026-12-21"
                    codigoError: null
                    mensaje: null
                  - operacionId: "a1b2c3d4-0000-4000-8000-000000000031"
                    numero: 1031
                    resultado: RECHAZADA
                    estado: RECHAZADA
                    estadoCargo: RECHAZADO
                    fechaCurse: "2026-12-14"
                    codigoError: SALDO_INSUFICIENTE
                    mensaje: Saldo insuficiente en la cuenta cargo
        '400':
          description: Lote vacío, con más de 10 operaciones, con repetidas (sin distinguir mayúsculas) o mal formado (LOTE_INVALIDO)
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
        '401':
          description: Sesión ausente o expirada
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }
        '403': { $ref: '#/components/responses/SinFuncionalidad' }
        '503':
          description: ms-operaciones no respondió dentro de 20 s (TIMEOUT_LIBERACION_MS) o respondió fuera del contrato
          content:
            application/problem+json:
              schema: { $ref: '#/components/schemas/Problema' }

  /operaciones/bandeja-liberacion:
    get:
      summary: Bandeja de liberación de la empresa activa
      description: >-
        Misma autorización que la liberación (LIBERAR). Devuelve las operaciones FIRMADAS de la empresa activa con
        cargo SIN_CARGO y fecha de curse desde hoy, ordenadas por fecha de curse y número. Desde las 16:00,
        corteHorario es true y las de hoy vienen con liberableAhora en false. saldos son todas las cuentas de la
        empresa según el core (informativos), o null si el core no respondió.
      operationId: bandejaLiberacion
      responses:
        '200':
          description: Bandeja (las operaciones pueden ser una lista vacía)
          content:
            application/json:
              schema: { $ref: '#/components/schemas/BandejaLiberacion' }
        '401': { $ref: '#/components/responses/NoAutenticado' }
        '403': { $ref: '#/components/responses/SinFuncionalidad' }

components:
  securitySchemes:
    cookieSesion:
      type: apiKey
      in: cookie
      name: TAV_SESSION
      description: JWT de sesión emitido por POST /auth/login (HttpOnly, SameSite=Strict; Secure según COOKIE_SECURE). Incluye la empresa activa. Ventana deslizante de 15 min y tope de 8 h.
  responses:
    NoAutenticado:
      description: Sesión ausente o expirada
      content:
        application/problem+json:
          schema: { $ref: '#/components/schemas/Problema' }
    SinFuncionalidad:
      description: El usuario no tiene la funcionalidad requerida (o no es apoderado, para firmar) en la empresa activa
      content:
        application/problem+json:
          schema: { $ref: '#/components/schemas/Problema' }
          example:
            title: Acceso denegado
            status: 403
            codigo: SIN_FUNCIONALIDAD
  schemas:
    RegistroOperacionRequest:
      type: object
      required: [cuentaCargo, rutBeneficiario, nombreBeneficiario, bancoAbonoCodigo, cuentaAbono, monto, fechaCurse]
      properties:
        cuentaCargo: { type: string, pattern: '^[0-9]{1,20}$' }
        rutBeneficiario: { type: string, description: 'Módulo 11. El BFF acepta puntos y k minúscula y lo normaliza a 76543210-3 antes de enviarlo a ms-operaciones, que exige el formato sin puntos y con guion' }
        nombreBeneficiario: { type: string, minLength: 2, maxLength: 120, description: Se recortan los espacios de los extremos }
        bancoAbonoCodigo: { type: string, pattern: '^[0-9]{3}$' }
        cuentaAbono: { type: string, pattern: '^[0-9]{1,20}$' }
        monto: { type: integer, format: int64, minimum: 1, maximum: 999999999999999, description: 'Pesos chilenos, entero JSON (sin strings ni decimales). El máximo es el límite técnico de numeric(15,0); RN-03 no fija un máximo de negocio' }
        fechaCurse: { type: string, format: date, description: Hábil, entre hoy y hoy+15 (hora de Chile); desde las 16:00 no puede ser hoy }
        glosa: { type: string, maxLength: 100, nullable: true, description: Vacía o solo espacios se guarda como null }
    Operacion:
      type: object
      properties:
        id: { type: string, format: uuid }
        numero: { type: integer, format: int64 }
        cuentaCargo: { type: string }
        rutBeneficiario: { type: string }
        nombreBeneficiario: { type: string }
        bancoAbonoCodigo: { type: string }
        bancoAbonoNombre: { type: string, description: Nombre del banco al momento del registro }
        cuentaAbono: { type: string }
        monto: { type: integer, format: int64 }
        fechaCurse: { type: string, format: date }
        glosa: { type: string, nullable: true }
        estado: { $ref: '#/components/schemas/EstadoOperacion' }
        estadoCargo: { type: string, enum: [SIN_CARGO, PENDIENTE, EN_PROCESO, APLICADO, RECHAZADO, REVERSADO] }
        creadoEn: { type: string, format: date-time }
    OperacionBandeja:
      type: object
      properties:
        id: { type: string, format: uuid }
        numero: { type: integer, format: int64 }
        cuentaCargo: { type: string, description: Cuenta de la propia empresa; el portal la muestra enmascarada }
        nombreBeneficiario: { type: string }
        bancoAbonoNombre: { type: string }
        monto: { type: integer, format: int64 }
        fechaCurse: { type: string, format: date }
        estado: { type: string, enum: [REGISTRADA, FIRMA_PARCIAL] }
    OperacionResumen:
      type: object
      properties:
        id: { type: string, format: uuid }
        numero: { type: integer, format: int64 }
        cuentaCargo: { type: string, description: Completa; la consulta no la enmascara }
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
        totalPaginas: { type: integer, description: 0 si no hay resultados }
    UsuarioRef:
      type: object
      properties:
        id: { type: string, format: uuid }
        rut: { type: string, nullable: true }
        nombre: { type: string, nullable: true, description: null si ms-usuarios no respondió o el usuario no está vinculado }
    OperacionDetalle:
      allOf:
        - $ref: '#/components/schemas/Operacion'
        - type: object
          properties:
            grupoFirmaCompleta: { type: string, nullable: true }
            motivoRechazo: { type: string, nullable: true, enum: [SALDO_INSUFICIENTE, CUENTA_BLOQUEADA, TIMEOUT_CORE] }
            usuarioRegistro: { $ref: '#/components/schemas/UsuarioRef' }
            usuarioLiberacion:
              allOf: [{ $ref: '#/components/schemas/UsuarioRef' }]
              nullable: true
              description: Quién liberó o intentó liberar (también en un rechazo del core)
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
                  evento: { type: string, enum: [REGISTRO, FIRMA, FIRMA_RECHAZADA, LIBERACION, CARGO_PROGRAMADO, RECHAZO_CORE, ANULACION, CADUCIDAD], description: CARGO_PROGRAMADO está reservado para HU-09 y hoy no se emite }
                  usuario: { allOf: [{ $ref: '#/components/schemas/UsuarioRef' }], nullable: true, description: null si lo generó un job }
                  detalle: { type: string, nullable: true, description: "Código del rechazo, grupo de la firma o CARGO_NO_EJECUTADO (caducidad de una LIBERADA con el cargo pendiente)" }
                  ocurridoEn: { type: string, format: date-time }
    BandejaLiberacion:
      type: object
      properties:
        corteHorario: { type: boolean, description: true desde las 16:00 (America/Santiago) }
        saldos:
          type: array
          nullable: true
          description: null si el core no respondió; [] si la empresa no tiene cuentas
          items:
            type: object
            properties:
              cuenta: { type: string, description: Cuenta de la propia empresa; el portal la muestra enmascarada }
              saldo: { type: integer, format: int64 }
              bloqueada: { type: boolean }
        operaciones:
          type: array
          items:
            type: object
            properties:
              id: { type: string, format: uuid }
              numero: { type: integer, format: int64 }
              cuentaCargo: { type: string }
              nombreBeneficiario: { type: string }
              bancoAbonoNombre: { type: string }
              monto: { type: integer, format: int64 }
              fechaCurse: { type: string, format: date }
              liberableAhora: { type: boolean, description: false para las de hoy desde las 16:00 }
    EstadoOperacion:
      type: string
      enum: [REGISTRADA, FIRMA_PARCIAL, FIRMADA, LIBERADA, RECHAZADA, ANULADA, CADUCADA]
    LoteLiberacionRequest:
      type: object
      required: [operacionIds]
      properties:
        operacionIds:
          type: array
          minItems: 1
          maxItems: 10
          uniqueItems: true
          items: { type: string, format: uuid }
    LoteFirmaRequest:
      allOf:
        - $ref: '#/components/schemas/LoteLiberacionRequest'
        - type: object
          required: [codigoTotp]
          properties:
            codigoTotp: { type: string, pattern: '^[0-9]{6}$', description: Clave dinámica TOTP de 6 dígitos }
    Resumen:
      type: object
      properties:
        total: { type: integer }
        exitosas: { type: integer }
        rechazadas: { type: integer }
    ResultadoBase:
      type: object
      required: [operacionId, resultado]
      properties:
        operacionId: { type: string, format: uuid }
        numero: { type: integer, format: int64, nullable: true, description: 'null si la operación no existe, es de otra empresa o no se pudo leer' }
        estado:
          allOf: [{ $ref: '#/components/schemas/EstadoOperacion' }]
          nullable: true
          description: null en los mismos casos que numero
        codigoError:
          type: string
          nullable: true
          enum: [SIN_PODERES, MONTO_EXCEDIDO, FIRMA_DUPLICADA, ESTADO_INVALIDO, OPERACION_NO_ENCONTRADA, SERVICIO_NO_DISPONIBLE, CORTE_HORARIO, SALDO_INSUFICIENTE, CUENTA_BLOQUEADA, TIMEOUT_CORE]
        mensaje: { type: string, nullable: true }
    LoteFirmaResponse:
      type: object
      properties:
        resumen: { $ref: '#/components/schemas/Resumen' }
        resultados:
          type: array
          items:
            allOf:
              - $ref: '#/components/schemas/ResultadoBase'
              - type: object
                properties:
                  resultado: { type: string, enum: [FIRMA_COMPLETA, FIRMA_PARCIAL, RECHAZADA] }
                  grupo: { type: string, nullable: true, description: 'Grupo de poderes que completó la firma (FIRMA_COMPLETA) o grupo pendiente del firmante (FIRMA_PARCIAL); null si se rechazó' }
    LoteLiberacionResponse:
      type: object
      properties:
        resumen: { $ref: '#/components/schemas/Resumen' }
        resultados:
          type: array
          items:
            allOf:
              - $ref: '#/components/schemas/ResultadoBase'
              - type: object
                properties:
                  resultado: { type: string, enum: [LIBERADA, RECHAZADA] }
                  estadoCargo:
                    type: string
                    nullable: true
                    enum: [SIN_CARGO, PENDIENTE, EN_PROCESO, APLICADO, RECHAZADO, REVERSADO]
                    description: 'SIN_CARGO en un rechazo local; EN_PROCESO si el cargo quedó indeterminado (la reversa falló); null en los mismos casos que numero'
                  fechaCurse: { type: string, format: date, nullable: true, description: 'Para el texto "cargo programado para el dd/mm"; null en los mismos casos que numero' }
    Problema:
      type: object
      description: RFC 7807
      properties:
        type: { type: string, format: uri }
        title: { type: string }
        status: { type: integer }
        detail: { type: string }
        codigo: { type: string }
        errores:
          type: array
          items:
            type: object
            properties:
              campo: { type: string }
              codigo: { type: string }
```

**Autenticación y sesión (HU-01)**

Endpoints públicos del BFF que complementan la especificación anterior. Todos responden `application/json` y, en caso de error, `application/problem+json`.

| Método y ruta | Sesión | Request | Respuesta OK | Errores |
|---|---|---|---|---|
| `POST /api/v1/auth/login` | No | `{rut, password}`. El RUT se acepta con o sin puntos y se valida con módulo 11; el password admite hasta 72 bytes | `200 SesionResponse` + `Set-Cookie: TAV_SESSION` | 400 `SOLICITUD_INVALIDA` (`errores[]`: `RUT_INVALIDO`, `OBLIGATORIO`, `LONGITUD_INVALIDA`, `VALOR_INVALIDO`) · 401 `CREDENCIALES_INVALIDAS` · 403 `SIN_EMPRESAS` · 503 `SERVICIO_NO_DISPONIBLE` |
| `POST /api/v1/auth/logout` | No (idempotente) | — | `204` + cookie borrada (`Max-Age=0`) | — |
| `GET /api/v1/sesion` | Sí | — | `200 SesionResponse` y renueva la cookie | 401 `NO_AUTENTICADO` |
| `GET /api/v1/salud` | Sí | — | `200 {estado, servicios}` (503 si alguno está caído) | 401 `NO_AUTENTICADO` |
| `GET /api/v1/salud/vivo` | No | — | `200 {estado: "UP"}` (healthcheck del BFF) | — |
| `GET /api/v1/token-virtual` | Sí, **sin renovarla** (HU-10) | — | `200 {codigo, segundosRestantes}` del usuario conectado, con `Cache-Control: no-store`. `codigo` es texto de 6 dígitos (conserva los ceros) y `segundosRestantes` va de 1 a 30 | 401 `NO_AUTENTICADO` · 403 `SIN_FUNCIONALIDAD` (no es APODERADO en la empresa activa) · 404 `TOKEN_VIRTUAL_NO_DISPONIBLE` (ms-usuarios sin el perfil `demo`) · 503 `SERVICIO_NO_DISPONIBLE` |

```yaml
SesionResponse:
  type: object
  properties:
    usuario: { type: object, properties: { id: { type: string, format: uuid }, rut: { type: string }, nombre: { type: string } } }
    empresaActiva:
      type: object
      description: La primera empresa del usuario por razón social (HU-02 mínima, sin selector)
      properties:
        id: { type: string, format: uuid }
        rut: { type: string }
        razonSocial: { type: string }
        tipo: { type: string, enum: [DELEGADO, APODERADO] }
        funcionalidades: { type: array, items: { type: string, enum: [REGISTRAR, FIRMAR, LIBERAR, ANULAR, CONSULTAR] } }
    empresas: { type: array, items: { type: object, properties: { id: { type: string }, rut: { type: string }, razonSocial: { type: string } } } }
```

Una petición con sesión vigente renueva la cookie (ventana deslizante de 15 min, con un tope de 8 h desde el login). El 401 de login es siempre el mismo, exista o no el RUT.

**Catálogos (HU-11 y HU-12a)**

Requieren sesión, pero no una funcionalidad concreta. Bancos y feriados con rango responden con `Cache-Control: private, max-age=300`; feriados sin rango y cuentas, con `private, no-cache` (dependen del día o de la empresa activa).

| Método y ruta | Respuesta OK | Errores |
|---|---|---|
| `GET /api/v1/catalogos/feriados[?desde=&hasta=]` | `200 {hoy, fechaMinimaCurse, desde, hasta, feriados: [{fecha, descripcion}]}`. Sin parámetros, el rango es hoy..hoy+15 (RN-04), con `hoy` en hora de Chile: el selector de fecha no depende de la zona del navegador. `fechaMinimaCurse` es hoy antes de las 16:00 y mañana desde las 16:00 (HU-03); es una ayuda para el selector, la regla la impone ms-operaciones con `CORTE_HORARIO` | 401 `NO_AUTENTICADO` · 400 `SOLICITUD_INVALIDA` (`OBLIGATORIO`, `VALOR_INVALIDO`, `RANGO_INVALIDO`) · 422 `CALENDARIO_NO_DISPONIBLE` · 503 |
| `GET /api/v1/catalogos/bancos?servicio=LBTR\|TEF` | `200 [{codigo, nombre}]`: bancos vigentes y habilitados en el servicio, ordenados por nombre | 401 · 400 (`servicio`: `OBLIGATORIO` o `VALOR_INVALIDO`) · 503 |
| `GET /api/v1/catalogos/cuentas` | `200 [{numero, moneda}]`: cuentas de la **empresa activa** (el RUT sale de la sesión; los parámetros se ignoran). Incluye las bloqueadas y no trae saldo: el saldo solo se muestra al liberar y el bloqueo lo controla el core al cargar | 401 · 503 |

**Catálogo de códigos de error de negocio**

| Código | HTTP | Cuándo |
|---|---|---|
| `SOLICITUD_INVALIDA` | 400 | Body, parámetros o JSON inválidos; el detalle va en `errores[]` |
| `RUT_INVALIDO` | 400 | RUT (de login o del beneficiario) que no supera el módulo 11 |
| `NO_AUTENTICADO` | 401 | Sin cookie de sesión, o con una cookie expirada o manipulada |
| `CREDENCIALES_INVALIDAS` | 401 | RUT o contraseña incorrectos, o usuario inactivo (mensaje genérico) |
| `SIN_EMPRESAS` | 403 | Credenciales correctas, pero sin empresas activas |
| `SERVICIO_NO_DISPONIBLE` | 503 | Un microservicio no responde o falla durante el login |
| `TOKEN_INTERNO_INVALIDO` | 401 | (Interno, servicio a servicio) JWT interno ausente o inválido |
| `CALENDARIO_NO_DISPONIBLE` | 422 | No hay feriados cargados para algún año de la fecha o del rango |
| `BANCO_NO_ENCONTRADO` | 404 | (Interno) El código no existe en ms-bancos |
| `CUENTA_NO_ENCONTRADA` | 404 | (Interno) La cuenta no existe en el core |
| `CARGO_NO_ENCONTRADO` | 404 | (Interno) La operación no tiene un cargo aplicado en el core |
| `CARGO_INCONSISTENTE` | 409 | (Interno) El `idOperacion` ya tiene un cargo con otra cuenta u otro monto |
| `CARGO_REVERSADO` | 409 | (Interno) El cargo de la operación ya fue reversado |
| `TIEMPO_EXCEDIDO` | 504 | (Interno) Escenario forzado de timeout del core; el cargo no se aplica |
| `ACCESO_DENEGADO` | 403 | (Interno) Token de servicio fuera de las rutas declaradas, token de usuario con otro `usuarioId`, o `totp/actual` sin ser APODERADO en la empresa activa |
| `TOTP_NO_CONFIGURADO` | 409 | (Interno) `totp/actual` de un usuario sin semilla, con una semilla ilegible o inexistente |
| `TOKEN_VIRTUAL_NO_DISPONIBLE` | 404 | El token virtual no existe en esta instalación (ms-usuarios sin el perfil `demo`) |
| `MONTO_INVALIDO` | 400 | Monto < 1, no entero (texto o decimal) o mayor que 999.999.999.999.999 |
| `FECHA_FUERA_RANGO` | 400 | Fecha de curse anterior a hoy o posterior a hoy + 15, o fuera del calendario cargado |
| `OBLIGATORIO` · `VALOR_INVALIDO` · `LONGITUD_INVALIDA` | 400 (en `errores[]`) | Campo ausente o vacío · formato o tipo incorrecto · largo fuera de lo permitido |
| `RANGO_INVALIDO` | 400 (en `errores[]`) | Rango de fechas con `desde` posterior a `hasta`, o más largo que lo permitido (catálogo de feriados; consulta de operaciones, 366 días) |
| `FECHA_NO_HABIL` | 400 | Sábado, domingo o feriado |
| `LOTE_INVALIDO` | 400 | 0 o más de 10 operaciones, o IDs repetidos |
| `TOTP_INVALIDO` | 401 | Código incorrecto, expirado o ya usado |
| `SIN_FUNCIONALIDAD` | 403 | El usuario no tiene la funcionalidad (o no es apoderado, para firmar) |
| `CUENTA_NO_PERTENECE` | 422 | Cuenta cargo no es de la empresa activa |
| `BANCO_NO_PARTICIPA` | 422 | Banco inexistente, no vigente o fuera de LBTR |
| `CORTE_HORARIO` | 422 | Registro con fecha de curse = hoy desde las 16:00 (hora de Chile) |
| `CUENTA_ABONO_IGUAL_CARGO` | 422 | Banco abono 101 (Austral) y cuenta abono igual a la cuenta cargo |
| `SIN_PODERES` | por operación | Firmante sin grupo en la cuenta |
| `MONTO_EXCEDIDO` | por operación | Ningún grupo del firmante cubre el monto |
| `FIRMA_DUPLICADA` | por operación | El usuario ya firmó la operación |
| `OPERACION_NO_ENCONTRADA` | por operación / 404 | El ID no existe o no pertenece a la empresa activa. En el detalle de la consulta (HU-06) es un 404, también con un id que no es UUID |
| `ESTADO_INVALIDO` | por operación / 409 | La operación no está en un estado que admita la acción. En la firma y la liberación va por operación; en la anulación (HU-07) es un 409 con el motivo en `detail` |
| `SERVICIO_NO_DISPONIBLE` | por operación | **Firma:** sim-firmas-poderes o la base no responden, o se agotó el plazo de 2 s del lote; la operación no cambia de estado (si no se pudo leer, `numero` y `estado` van en null). **Liberación:** se agotó el plazo de 8 s del lote, el core no se pudo contactar o respondió 404 `CUENTA_NO_ENCONTRADA` (la operación sigue FIRMADA / `SIN_CARGO`), o la base falló; si el fallo ocurrió con el cargo ya en curso (409 `CARGO_INCONSISTENTE`, o la base cayó después del cargo) la operación queda FIRMADA con `estadoCargo: EN_PROCESO`, fuera de la bandeja, para la conciliación futura |
| `CORTE_HORARIO` | por operación | Liberación de una operación del día desde las 16:00 |
| `SALDO_INSUFICIENTE` | por operación | El core rechaza por saldo |
| `CUENTA_BLOQUEADA` | por operación | El core rechaza por bloqueo |
| `TIMEOUT_CORE` | por operación | Sin respuesta del core; se instruyó la reversa |

---

## 5. Historias de Usuario

### Backlog completo

| ID | Historia | Prioridad | Estimación (SP) | Estado |
|---|---|---|---|---|
| TEC-01 | Scaffolds de la arquitectura conectados en docker-compose | Alta | — | ✅ Entrega 2 (PR #15) |
| HU-01 | Iniciar sesión con RUT y contraseña | Alta | 3 | ✅ Entrega 2 (PR #16) |
| HU-02 | Seleccionar empresa y ver menú según funcionalidades | Alta | 3 | 🟡 Mínima (entregas 2 y final, decisión de Marco del 2026-12-16): menú perfilado; empresa activa = la primera, sin selector |
| **HU-03** | **Registrar transferencia de alto valor** | Alta | 8 | ✅ Entrega 2 (PR #19): **funcionalidad de extremo a extremo** |
| **HU-04** | **Firmar operaciones (individual o lote)** | Alta | 13 | ✅ Entrega final (PR #26) |
| **HU-05** | **Liberar operaciones (individual o lote)** | Alta | 13 | ✅ Entrega final (PR #28): sin el cargo programado de las 08:00 (HU-09) ni el job de conciliación |
| HU-06 | Consultar operaciones y ver detalle con historial | Media | 5 | ✅ Entrega final (PR #31): cuentas completas, nombres desde ms-usuarios y bitácora completa |
| HU-07 | Anular operación | Media | 3 | ✅ Entrega final (PR #33): de a una desde el detalle, sin motivo; no anula vencidas, LIBERADA ni cargo en curso |
| HU-08 | Caducidad automática a las 23:30 | Media | 3 | ✅ Entrega final (PR #35): también las rezagadas y las LIBERADA con el cargo pendiente; no las de cargo en curso |
| HU-09 | Cargo programado de operaciones liberadas con fecha futura | Media | 5 | ❌ Fuera de la entrega final (decisión de Marco del 2026-12-16; ADR-0001). La caducidad (HU-08) deja CADUCADAS las LIBERADA cuyo cargo no se ejecutó |
| HU-10 | Token virtual (pantalla web; CLI fuera por ADR-0001) | Media | 3 | ✅ Entrega final (PR #24): con sesión, solo el código propio y solo para apoderados |
| HU-11 | Catálogos de feriados y bancos | Alta | 3 | ✅ Entrega 2 (PR #17) |
| HU-12a | Simulador del core de cuentas (entrega 2: lo necesita HU-03) | Alta | 5 | ✅ Entrega 2 (PR #18) |
| HU-12b | Simulador de firmas y poderes (entrega final: lo necesita HU-04) | Alta | 3 | ✅ Entrega final (PR #22) |

A continuación se detallan las tres historias principales.

**Historia de Usuario 1**

#### HU-03 · Registrar transferencia de alto valor

| Campo | Valor |
|---|---|
| Prioridad | Alta (MoSCoW: Must) |
| Estimación | 8 SP |
| Dependencias | HU-01, HU-02, HU-11, HU-12a (cuentas del core) |
| Reglas | RN-01 a RN-07, RN-22 |

**Como** usuario de una empresa con la funcionalidad *Registrar* (delegado o apoderado),
**quiero** registrar una transferencia de alto valor indicando la cuenta cargo, el beneficiario, el banco y la cuenta de abono, el monto y la fecha de curse,
**para** dejarla preparada y que los apoderados de mi empresa puedan firmarla.

**Criterios de aceptación**

```gherkin
Característica: Registro de transferencia de alto valor

  Antecedentes:
    Dado que "Ana Delegada" inició sesión
    Y su empresa activa es "Inversiones Los Robles SpA"
    Y tiene la funcionalidad "REGISTRAR"
    Y hoy es "2026-10-26" (lunes, hábil)

  Escenario: Registro exitoso
    Cuando completa cuenta cargo "0011223344", RUT beneficiario "76.543.210-3",
      nombre "Servicios Andes SpA", banco "Banco Cordillera", cuenta abono "987654321",
      monto "120.000.000" y fecha de curse "2026-10-27"
    Y presiona "Registrar"
    Entonces la operación se crea en estado "REGISTRADA", con estado de cargo "SIN_CARGO" y un número correlativo (desde 1000)
    Y se muestra el mensaje "Operación N° {numero} registrada" y el formulario se limpia
    Y el historial guarda el evento "REGISTRO" con el usuario de Ana
    Y queda disponible para la bandeja de firma de los apoderados (HU-04)

  Escenario: RUT inválido
    Cuando ingresa el RUT beneficiario "76.543.210-9"
    Entonces se muestra "RUT inválido" junto al campo
    Y el botón "Registrar" queda deshabilitado

  Escenario: Fecha no hábil
    Cuando selecciona como fecha de curse un sábado o un feriado legal
    Entonces se muestra "Debe seleccionar una fecha hábil"
    Y no se permite continuar con el registro

  Escenario: Fecha fuera de rango
    Cuando intenta seleccionar "2026-11-11" (hoy + 16 días)
    Entonces la fecha no se puede seleccionar
    Y si la petición llega al backend, responde con el error "FECHA_FUERA_RANGO"

  Escenario: Fecha de hoy después del corte de las 16:00
    Dado que son las 16:00 o más (hora de Chile)
    Cuando registra con fecha de curse igual a hoy
    Entonces el backend responde 422 con el código "CORTE_HORARIO" y no se crea la operación
    Y el selector de fecha empieza en el próximo día hábil

  Escenario: Cuenta abono igual a la cuenta cargo
    Cuando elige el banco "Banco Austral" (101) y la cuenta abono "0011223344", igual a la cuenta cargo
    Entonces el backend responde 422 con el código "CUENTA_ABONO_IGUAL_CARGO"
    Pero con otra cuenta de la misma empresa en Banco Austral ("0011223345") la operación se registra

  Escenario: Operaciones duplicadas
    Cuando registra dos veces la misma operación
    Entonces se crean dos operaciones con números distintos (el control lo hace el usuario al firmar y liberar)

  Escenario: Monto menor al mínimo
    Cuando ingresa el monto "0"
    Entonces se muestra "El monto mínimo es $1"

  Escenario: El monto no se valida contra los poderes al registrar
    Cuando registra una operación por "$5.000.000.000"
    Entonces la operación se registra en estado "REGISTRADA"

  Escenario: Cuenta cargo ajena (validación en el backend)
    Cuando la petición se envía con una cuenta cargo que no pertenece a la empresa activa
    Entonces el backend responde 422 con el código "CUENTA_NO_PERTENECE"
    Y no se crea la operación

  Escenario: Usuario sin funcionalidad
    Dado que "Bruno Apoderado" no tiene la funcionalidad "REGISTRAR"
    Entonces no ve la opción "Registrar" en el menú
    Y si invoca el endpoint directamente recibe 403 "SIN_FUNCIONALIDAD"
```

**Notas**
- El selector de cuenta cargo muestra solo las cuentas de la empresa activa (sim-core-cuentas).
- El selector de banco muestra solo los bancos que participan en LBTR (ms-bancos).
- El selector de fecha deshabilita fines de semana, feriados (ms-feriados) y fechas fuera de rango.
- Se guarda el evento `REGISTRO` en el historial.
- El banco abono debe estar vigente y con LBTR habilitado; si no, 422 `BANCO_NO_PARTICIPA`. Si un servicio de catálogo no responde, 503 `SERVICIO_NO_DISPONIBLE` y no se crea la operación.
- La cuenta cargo bloqueada se puede registrar: el bloqueo lo controla el core al liberar (HU-12a).
- Spec técnica y plan de pruebas: `docs/specs/HU-03-registro.md`.

**Definition of Done:** criterios de aceptación automatizados (unitarios, integración y e2e del escenario feliz), validaciones replicadas en el backend, OpenAPI actualizada y revisión de código aprobada.

**Historia de Usuario 2**

#### HU-04 · Firmar operaciones (individual o lote)

| Campo | Valor |
|---|---|
| Prioridad | Alta (Must) |
| Estimación | 13 SP |
| Dependencias | HU-03, HU-10, HU-12b (sim-firmas-poderes) |
| Reglas | RN-07 a RN-15 |

**Como** apoderado de una empresa con la funcionalidad *Firmar*,
**quiero** firmar una o varias operaciones registradas (hasta 10 a la vez) con mi clave dinámica,
**para** autorizarlas según mis poderes legales y que queden listas para liberarse.

**Criterios de aceptación**

```gherkin
Característica: Firma de operaciones

  Antecedentes:
    Dado que la cuenta "0011223344" tiene los grupos de poderes:
      | grupo            | tipo       | límite      | miembros      |
      | Gerencia General | INDIVIDUAL | 50.000.000  | Bruno         |
      | Directorio       | CONJUNTO   | 500.000.000 | Carla, Diego  |
      | Jefatura         | INDIVIDUAL | 5.000.000   | Elena         |

  Escenario: Firma individual que completa la operación
    Dado una operación REGISTRADA por $10.000.000 en la cuenta "0011223344"
    Cuando "Bruno" la firma con un TOTP válido
    Entonces la operación queda "FIRMADA" con el grupo "Gerencia General"

  Escenario: Firma conjunta en dos pasos
    Dado una operación REGISTRADA por $120.000.000
    Cuando "Carla" la firma con un TOTP válido
    Entonces la operación queda en "FIRMA_PARCIAL"
    Cuando "Diego" la firma con un TOTP válido
    Entonces la operación queda "FIRMADA" con el grupo "Directorio"

  Escenario: Monto excedido
    Dado una operación REGISTRADA por $10.000.000
    Cuando "Elena" la firma
    Entonces su firma se rechaza con "MONTO_EXCEDIDO"
    Y la operación permanece en "REGISTRADA"

  Escenario: Sin poderes
    Cuando "Felipe" firma cualquier operación de la cuenta "0011223344"
    Entonces su firma se rechaza con "SIN_PODERES"

  Escenario: Firma duplicada
    Dado que "Carla" ya firmó una operación en "FIRMA_PARCIAL"
    Cuando "Carla" vuelve a firmarla
    Entonces su firma se rechaza con "FIRMA_DUPLICADA" y el estado no cambia

  Escenario: Lote con resultados mixtos
    Cuando "Carla" firma un lote con tres operaciones:
      una de $40.000.000 ya firmada antes por "Diego", una de $120.000.000 sin firmas y una de $800.000.000
    Entonces la respuesta indica por operación: "FIRMA_COMPLETA", "FIRMA_PARCIAL" y "RECHAZADA - MONTO_EXCEDIDO"
    Y solo cambian de estado las dos primeras

  Escenario: Lote de más de 10 operaciones
    Cuando intenta seleccionar una undécima operación
    Entonces la interfaz lo impide con el mensaje "Máximo 10 operaciones por lote"
    Y el backend rechaza lotes de más de 10 con "LOTE_INVALIDO"

  Escenario: TOTP inválido
    Cuando confirma la firma con un código incorrecto o ya utilizado
    Entonces se muestra "Clave dinámica inválida"
    Y ninguna operación del lote cambia de estado

  Escenario: Delegado no puede firmar
    Dado que "Ana Delegada" es DELEGADO en la empresa
    Entonces no ve el menú "Firmar"
    Y si invoca el endpoint recibe 403 "SIN_FUNCIONALIDAD"
```

**Notas**
- La bandeja muestra las operaciones REGISTRADA y FIRMA_PARCIAL de la empresa activa que todavía se pueden firmar, sin filtrar por los poderes del usuario (los evalúa sim-firmas-poderes al firmar; confirmado por Marco en la revisión). Las que **ya firmó no aparecen** (decisión de Marco, spec HU-04), ni las vencidas o las de hoy desde las 16:00 (F3).
- Cada operación del lote se procesa en su propia transacción, con bloqueo optimista (la versión va en el `UPDATE`). Si hay conflicto de concurrencia, se reintenta una vez releyendo las firmas; si vuelve a fallar → `ESTADO_INVALIDO`.
- Si el simulador de poderes no responde, esa operación y las siguientes del lote responden `SERVICIO_NO_DISPONIBLE` sin volver a llamarlo (salvo las que ya fallan por una validación local).
- El lote tiene un presupuesto de **2 s** (`tav.firma.presupuesto`), que se revisa antes de cada operación. Pasado ese plazo, las restantes responden `SERVICIO_NO_DISPONIBLE` sin tocar la base ni el simulador, para responder antes de que el BFF corte a los 10 s y no informar un error de algo que sí se firmó.
- Una falla de la base en una operación solo rechaza esa operación (RN-14); el lote responde 200 igual. Si la falla ocurre al guardar la firma, no se registra `FIRMA_RECHAZADA` y se informa el estado releído.
- Las firmas rechazadas se guardan en el historial como `FIRMA_RECHAZADA`, con el motivo.

**Definition of Done:** algoritmo de evaluación cubierto al 100 % por tests unitarios con la tabla de casos anterior, test de contrato con sim-firmas-poderes, e2e de firma conjunta y revisión de código aprobada.

**Historia de Usuario 3**

#### HU-05 · Liberar operaciones (individual o lote)

| Campo | Valor |
|---|---|
| Prioridad | Alta (Must) |
| Estimación | 13 SP |
| Dependencias | HU-04, HU-09 (fuera de la entrega final), HU-12a (sim-core-cuentas) |
| Reglas | RN-07, RN-14, RN-16 a RN-19 |

**Como** usuario de una empresa con la funcionalidad *Liberar* (delegado o apoderado),
**quiero** liberar una o varias operaciones firmadas (hasta 10 a la vez),
**para** que se ejecute el cargo en la cuenta corriente y la transferencia se envíe por LBTR.

**Criterios de aceptación**

```gherkin
Característica: Liberación de operaciones

  Antecedentes:
    Dado que "Ana Delegada" tiene la funcionalidad "LIBERAR" en "Inversiones Los Robles SpA"

  Escenario: Liberación del día dentro del horario
    Dado una operación FIRMADA por $120.000.000 con fecha de curse hoy en la cuenta "0011223344"
    Y son las 15:30
    Cuando Ana la libera
    Entonces se carga $120.000.000 en la cuenta "0011223344"
    Y la operación queda "LIBERADA" con estado de cargo "APLICADO"

  Escenario: Corte horario
    Dado una operación FIRMADA con fecha de curse hoy
    Y son las 16:00
    Cuando Ana intenta liberarla
    Entonces se rechaza con "CORTE_HORARIO"
    Y la operación permanece "FIRMADA"

  Escenario: Liberación de operación con fecha futura
    Dado una operación FIRMADA con fecha de curse "2026-10-30"
    Y son las 22:00 del "2026-10-26"
    Cuando Ana la libera
    Entonces la operación queda "LIBERADA" con estado de cargo "PENDIENTE"
    Y el "2026-10-30" a las 08:00 se ejecuta el cargo automáticamente  # HU-09: fuera de esta entrega (ADR-0001)

  Escenario: Saldo insuficiente
    Dado una operación FIRMADA de hoy en la cuenta "0011223345" (saldo $1.000.000) por $10.000.000
    Cuando Ana la libera
    Entonces la operación queda "RECHAZADA" con el motivo "SALDO_INSUFICIENTE"

  Escenario: Cuenta bloqueada
    Dado una operación FIRMADA de hoy en la cuenta bloqueada "0011223346"
    Cuando Ana la libera
    Entonces la operación queda "RECHAZADA" con el motivo "CUENTA_BLOQUEADA"

  Escenario: Timeout del core
    Dado una operación FIRMADA de hoy en la cuenta "0011223347"
    Cuando Ana la libera y el core no responde dentro del timeout
    Entonces se instruye la reversa del cargo
    Y la operación queda "RECHAZADA" con el motivo "TIMEOUT_CORE" y el estado de cargo "REVERSADO"
    Y no se reintenta la liberación

  Escenario: Lote con resultados mixtos
    Cuando Ana libera un lote con una operación de la cuenta "0011223344" y otra de la cuenta "0011223345"
    Entonces la primera queda "LIBERADA" y la segunda "RECHAZADA - SALDO_INSUFICIENTE"
    Y la respuesta informa el resultado de cada una

  Escenario: Solo operaciones firmadas
    Cuando la petición incluye una operación en "FIRMA_PARCIAL"
    Entonces esa operación se informa con "ESTADO_INVALIDO" sin afectar al resto del lote

  # Escenarios agregados en la spec de HU-05 (decisiones de Marco del 2026-12-15)
  Escenario: Fecha de curse vencida
    Dado una operación FIRMADA con fecha de curse de ayer
    Cuando Ana intenta liberarla
    Entonces se rechaza con "ESTADO_INVALIDO" ("La fecha de curse ya pasó")
    Y no aparece en la bandeja de liberación

  Escenario: Bandeja después de las 16:00
    Dado son las 16:30
    Cuando Ana abre la bandeja de liberación
    Entonces ve la alerta de corte horario
    Y las operaciones con fecha de hoy aparecen pero no se pueden seleccionar
    Y las de fecha futura sí se pueden seleccionar

  Escenario: Lote que agota su tiempo
    Dado un lote cuyas primeras operaciones consumieron el presupuesto de tiempo
    Entonces las operaciones restantes se informan con "SERVICIO_NO_DISPONIBLE"
    Y siguen FIRMADAS, sin que se envíe nada al core

  Escenario: Saldos en el encabezado
    Cuando Ana abre la bandeja de liberación
    Entonces ve el saldo disponible de cada cuenta corriente de la empresa activa
    Y si el core no responde, la bandeja se muestra igual con el aviso "Saldos no disponibles"
```

**Notas** (spec: `docs/specs/HU-05-liberacion.md`)
- La bandeja muestra las operaciones FIRMADAS con cargo `SIN_CARGO` y fecha de curse desde hoy, con los saldos de todas las cuentas de la empresa como encabezado. Desde las 16:00 avisa de que solo se pueden liberar las de fecha futura y deshabilita las de hoy.
- Antes de llamar al core se guarda `estado_cargo = EN_PROCESO` con la versión en el `UPDATE`: una segunda liberación concurrente de la misma operación la encuentra en curso y responde `ESTADO_INVALIDO`, sin un segundo cargo. Además, el cargo es idempotente por `idOperacion`.
- Solo un resultado **incierto** del core (timeout de lectura, conexión cortada después de enviar, 5xx o un 200 fuera del contrato) lleva reversa. Si la petición no llegó a salir (conexión rechazada), la operación vuelve a `SIN_CARGO`, sigue FIRMADA, responde `SERVICIO_NO_DISPONIBLE` y el resto del lote ya no llama al core (las de fecha futura sí se liberan). Un 404 `CUENTA_NO_ENCONTRADA` o un 409 `CARGO_INCONSISTENTE` no llevan reversa.
- El lote tiene un plazo de **8 s** (`tav.liberacion.presupuesto`, medido con el tiempo del sistema), que se revisa antes de leer cada operación; el BFF espera hasta 20 s (`TIMEOUT_LIBERACION_MS`), porque la operación en curso puede sumar el cargo (connect 1 s + read 3 s) y la reversa (otros 4 s). Con la base saturada al mismo tiempo que el core (esperas de conexión de 2 s por transacción) el peor caso puede pasar de 20 s: el BFF responde 503, el frontend recarga la bandeja y lo ya procesado queda guardado.
- Un 404 `CUENTA_NO_ENCONTRADA` del core (no debería ocurrir: la cuenta se validó al registrar) devuelve la operación a la bandeja con `SERVICIO_NO_DISPONIBLE`; se registra con `LOG.error`.
- Los rechazos que no cambian la operación (`CORTE_HORARIO`, `ESTADO_INVALIDO`, `OPERACION_NO_ENCONTRADA`, `SERVICIO_NO_DISPONIBLE`) no dejan evento en el historial; los del core quedan como `RECHAZO_CORE`, y las liberaciones como `LIBERACION`.
- En esos casos de cargo indeterminado (`EN_PROCESO`), el resultado conserva su código (`SERVICIO_NO_DISPONIBLE` o `TIMEOUT_CORE`), pero el mensaje es "Resultado del cargo en verificación, no reintente" (decisión de Marco en la revisión del PR).
- **Pendiente (riesgo conocido):** el job de conciliación no se construye. Una operación cuyo cargo quedó `EN_PROCESO` no vuelve a la bandeja y se resolvería consultando `GET /cargos/{idOperacion}`: la reversa falló, la base cayó después del cargo, el core respondió 409 `CARGO_INCONSISTENTE`, o la conexión con la base se cortó durante el commit del paso a `EN_PROCESO` (en ese caso la respuesta informa `SIN_CARGO` y el core nunca se llamó).
- **Hecho en HU-07:** la anulación rechaza las operaciones FIRMADA con cargo `EN_PROCESO`.

**Definition of Done:** tests con `Clock` fijo para el corte horario, tests de integración con WireMock para los cuatro resultados del core (OK, saldo, bloqueo, timeout + reversa), e2e del escenario feliz y revisión de código aprobada.

---

#### HU-07 · Anular operación

**Como** usuario con la funcionalidad `ANULAR` en la empresa activa,
**quiero** anular una operación que todavía no se liberó,
**para** que no siga el flujo de firma ni de liberación.

Spec técnica: [`docs/specs/HU-07-anular-operacion.md`](docs/specs/HU-07-anular-operacion.md). Reglas: RN-07 y RN-20.

```gherkin
Característica: Anular operación (HU-07)

  Antecedentes:
    Dado que Ana Delegada tiene ANULAR y CONSULTAR en Inversiones Los Robles

  Escenario: Anular una REGISTRADA, FIRMA_PARCIAL o FIRMADA sin cargo
    Dado una operación de Los Robles en uno de esos estados, con el cargo SIN_CARGO y fecha de curse desde hoy
    Cuando Ana la anula desde el detalle y confirma el diálogo
    Entonces ve "Operación N° X anulada" y la operación queda ANULADA, con sus firmas y su grupo
    Y el historial incluye el evento ANULACION de Ana
    Y la operación ya no aparece en las bandejas de firma ni de liberación

  Escenario: Estado, cargo o fecha que no admiten la anulación
    Dado una operación LIBERADA (cargo APLICADO o PENDIENTE), RECHAZADA, ANULADA, CADUCADA, FIRMADA con cargo
      EN_PROCESO o con fecha de curse anterior a hoy
    Cuando se pide su anulación
    Entonces se responde 409 ESTADO_INVALIDO con el motivo y la operación no cambia
    Y el detalle no muestra el botón "Anular operación"

  Escenario: Sin corte horario
    Dado una operación REGISTRADA con fecha de curse hoy
    Cuando Ana la anula a las 16:00 o a las 23:59
    Entonces queda ANULADA

  Escenario: Sin la funcionalidad, de otra empresa o inexistente
    Cuando Carla, que no tiene ANULAR, pide anular → 403 SIN_FUNCIONALIDAD (en el BFF y en el servicio)
    Cuando se pide anular una operación de otra empresa, inexistente o con un id que no es UUID → 404

  Escenario: Concurrencia
    Dado que una firma o una liberación cambió la operación entre la lectura y el guardado de la anulación
    Entonces la anulación relee una vez y decide con el estado nuevo
    Y si la anulación ganó, la firma o la liberación posterior responde ESTADO_INVALIDO sin llamar al core
```

**Notas técnicas**
- `UPDATE` defensivo: además de la versión, el `WHERE` exige un estado anulable y `estado_cargo = 'SIN_CARGO'`. Sin migraciones: `ANULADA` y `ANULACION` ya estaban en los CHECK.
- Anular no llama a ningún servicio externo: solo se anula sin cargo, así que no hay cargo que reversar.
- **Riesgo documentado:** una firma rechazada (`SIN_PODERES`, `MONTO_EXCEDIDO`) que se evaluó antes de la anulación y se guarda después deja su `FIRMA_RECHAZADA` en el historial, después de `ANULACION`. Es el comportamiento de HU-04, donde todos los rechazos van al historial sin control de versión.
- **HU-08:** una operación caducada ya no se anula (409 "La operación está Caducada y no se puede anular").

---

#### HU-08 · Caducidad automática a las 23:30

**Como** banco,
**quiero** que las operaciones que no se liberaron caduquen al final de su día de curse,
**para** que no queden operaciones vencidas pendientes de firma o de liberación.

Spec técnica: [`docs/specs/HU-08-caducidad.md`](docs/specs/HU-08-caducidad.md). Reglas: RN-21 (y la decisión de HU-07 sobre las LIBERADA con el cargo pendiente).

```gherkin
Característica: Caducidad automática a las 23:30 (HU-08)

  Escenario: Caducan las operaciones del día no liberadas
    Dado operaciones de hoy en REGISTRADA, FIRMA_PARCIAL y FIRMADA con el cargo SIN_CARGO
    Cuando se ejecuta la caducidad a las 23:30 de Chile
    Entonces quedan CADUCADA, con la versión + 1, y conservan sus firmas y su grupo
    Y cada una tiene un evento CADUCIDAD sin usuario ("Proceso automático") y sin detalle

  Escenario: Caduca una LIBERADA con el cargo programado sin ejecutar
    Dado una operación de hoy LIBERADA con el cargo PENDIENTE
    Cuando se ejecuta la caducidad
    Entonces queda CADUCADA con el cargo SIN_CARGO y conserva quién la liberó y cuándo
    Y su evento CADUCIDAD lleva el detalle "Cargo no ejecutado"

  Escenario: No caducan
    Dado operaciones LIBERADA con cargo APLICADO, RECHAZADA, ANULADA, CADUCADA, FIRMADA con cargo EN_PROCESO
      o con fecha de curse futura
    Cuando se ejecuta la caducidad
    Entonces ninguna cambia

  Escenario: Rezagadas
    Dado una REGISTRADA con fecha de curse de ayer (la caducidad de ayer no corrió)
    Cuando se ejecuta la caducidad de hoy
    Entonces queda CADUCADA

  Escenario: Hora de Chile y una sola ejecución
    Dado que el job se programa a las 23:30 en America/Santiago y con ShedLock
    Entonces se dispara a las 23:30 de Chile en verano y en invierno, y con varias instancias corre una sola vez
    Y si el cambio de hora de abril repite las 23:30, la segunda corrida no caduca nada

  Escenario: Concurrencia y fallas
    Dado que una anulación, una firma o una liberación cambió la operación entre la lectura y el guardado
    Entonces la caducidad relee una vez y decide con el estado nuevo
    Y si la caducidad ganó, la anulación responde 409 "La operación está Caducada y no se puede anular"
      y la firma o la liberación responden ESTADO_INVALIDO sin llamar al core
    Y si una operación falla (por ejemplo, un timeout de la base), esa no cambia y las demás caducan
```

**Notas técnicas**
- `CaducidadJob` (`infrastructure.scheduling`) con `@Scheduled(cron = "${tav.caducidad.cron:0 30 23 * * *}", zone = "America/Santiago")` y `@SchedulerLock(name = "caducidad", lockAtMostFor = "PT10M", lockAtLeastFor = "PT1M")`. Llama a `CaducarOperacionesUseCase`, que usa un único instante del `Clock` por corrida y registra en el log cuántas caducaron, cuántas se omitieron por concurrencia y cuántas fallaron.
- Una transacción por operación (ADR-0005) con el `UPDATE` defensivo de HU-07: el `WHERE` exige la versión leída y un estado y cargo caducables. Sin cambios en los CHECK: `CADUCADA` y `CADUCIDAD` ya existían. Migración nueva: `V5__shedlock.sql`.
- No hay endpoint para disparar el job ni cambios en el BFF. El frontend solo agrega la etiqueta "Cargo no ejecutado".
- **Riesgo aceptado:** si el servicio está caído a las 23:30, las operaciones caducan en la siguiente ejecución y solo queda en los logs (sin alertas).

---

## 6. Tickets de Trabajo

**Ticket 1**

### TAV-BE-04 · [Backend] Endpoint de firma en lote en ms-operaciones

| Campo | Valor |
|---|---|
| Tipo | Historia técnica (backend) |
| Historia | HU-04 |
| Estimación | 8 SP |
| Prioridad | Alta |
| Dependencias | TAV-DB-01 (schema `operaciones`), TAV-BE-07 (`POST /poderes/evaluar-firma` en sim-firmas-poderes), TAV-BE-02 (JWT interno) |

**Descripción.** Implementar `POST /operaciones/firmas` en `ms-operaciones`. Recibe un lote de 1 a 10 IDs de operaciones y firma cada una en nombre del usuario del contexto, evaluando sus poderes contra `sim-firmas-poderes`. Cada operación se procesa y responde de forma independiente.

**Alcance**
1. **Controlador** `FirmaController` (`infrastructure/web`):
   - DTO `LoteFirmaRequest` con `operacionIds` (`@Size(min=1,max=10)`, sin duplicados).
   - Lee el contexto del JWT interno (`usuarioId`, `rut`, `empresaId`, `empresaRut`, `tipo`, `funcionalidades`).
2. **Autorización:** `FIRMAR ∈ funcionalidades` y `tipo == APODERADO`. Si no se cumple, 403 `SIN_FUNCIONALIDAD`.
3. **Caso de uso** `FirmarLoteUseCase` (`application`). Para cada ID, en **transacción propia** (`TransactionTemplate` con `REQUIRES_NEW`; **implementado** con un método de repositorio por transacción y la versión en el `UPDATE`, misma semántica: spec HU-04, decisión 7):
   1. Cargar la operación por `id` y `empresaId`. Si no existe → `OPERACION_NO_ENCONTRADA`.
   2. Validar que el estado sea REGISTRADA o FIRMA_PARCIAL. Si no → `ESTADO_INVALIDO`.
   3. Si el usuario ya firmó → `FIRMA_DUPLICADA`.
   4. Llamar al puerto `PoderesPort.evaluarFirma(cuenta, monto, rutFirmante, firmantesPrevios)`.
   5. Según el resultado:
      - `SIN_PODERES` o `MONTO_EXCEDIDO`: registrar `FIRMA_RECHAZADA` en el historial, **sin cambiar el estado**.
      - `FIRMA_PARCIAL`: insertar la firma (`PARCIAL`) y cambiar el estado a FIRMA_PARCIAL.
      - `FIRMA_COMPLETA`: insertar la firma (`COMPLETA`), cambiar el estado a FIRMADA y guardar `grupo_firma_completa`.
   6. Registrar el evento en `historial_estado`.
   7. Ante `OptimisticLockException`: reintentar una vez y, si vuelve a fallar, devolver `ESTADO_INVALIDO`.
4. **Adaptador** `PoderesRestAdapter` (`infrastructure/client`): `RestClient` con timeout de 2 s. Si el simulador no está disponible, responder la operación con `SERVICIO_NO_DISPONIBLE` sin cambiar su estado.
5. **Respuesta** `200` con `resumen` y `resultados[]` según la OpenAPI (sección 4).
6. Documentar el endpoint con springdoc (`@Operation`, ejemplos).

**Criterios de aceptación**
- Se cumplen todos los escenarios Gherkin de HU-04 a nivel de API.
- Un lote de 10 operaciones responde en menos de 2 s con los simuladores locales.
- Una firma rechazada no modifica `operacion.estado` ni `operacion.version`.
- `UNIQUE (operacion_id, usuario_id)` nunca se viola en la respuesta: el caso duplicado se detecta antes y se informa como `FIRMA_DUPLICADA`.

**Tests**
- **Unitarios** del caso de uso con `PoderesPort` simulado: completa, parcial, sin poderes, monto excedido, duplicada, estado inválido y lote mixto.
- **Integración:** `@SpringBootTest` + Testcontainers PostgreSQL + WireMock para sim-firmas-poderes, verificando la persistencia de la firma y del historial.
- **Contrato** con sim-firmas-poderes mediante stubs de WireMock en el test de integración (sin Pact, ADR-0001).
- **Concurrencia:** dos firmas simultáneas de Carla y Diego sobre la misma operación terminan en FIRMADA con 2 firmas.

**Definition of Done:** código revisado, cobertura ≥ 85 % del paquete `application`, OpenAPI publicada, pipeline CI en verde.

> **Avance (HU-04, PR #26):** construido como se describe, con estas desviaciones:
> - el controlador se llama `FirmasController`;
> - la persistencia usa `JdbcTemplate` con una transacción por método (ADR-0005), no JPA;
> - no hay medición de cobertura (sin JaCoCo): en lugar del 85 %, cada criterio de aceptación tiene al menos un test (tabla criterio → test del PR #26), por la regla de verificación del `CLAUDE.md`.

**Ticket 2**

### TAV-FE-03 · [Frontend] Formulario de registro de transferencia

| Campo | Valor |
|---|---|
| Tipo | Historia técnica (frontend) |
| Historia | HU-03 |
| Estimación | 5 SP |
| Prioridad | Alta |
| Dependencias | TAV-FE-01 (layout y guards), endpoints del BFF: `GET /api/v1/catalogos/cuentas`, `/bancos?servicio=LBTR`, `/feriados`, `POST /api/v1/operaciones` |

**Descripción.** Crear la pantalla `features/registro` del portal Angular para registrar una transferencia de alto valor, con validaciones en línea y manejo de errores del backend.

**Alcance**
1. **Ruta** `/registro`, con carga diferida y protegida por `funcionalidadGuard('REGISTRAR')`.
2. **Formulario reactivo tipado** (`FormGroup<RegistroForm>`):

   | Campo | Control | Validaciones |
   |---|---|---|
   | Cuenta cargo | `mat-select` con número enmascarado (sin saldo: solo se muestra al liberar) | requerido |
   | RUT beneficiario | input con máscara `RutPipe` | requerido, `rutValidator` (módulo 11) |
   | Nombre beneficiario | input | requerido, 2–120 caracteres |
   | Banco abono | `mat-select` (solo LBTR) | requerido |
   | Cuenta abono | input numérico | requerido, solo dígitos, máximo 20 |
   | Monto | input con formato de miles CLP | requerido, entero ≥ 1 |
   | Fecha de curse | `mat-datepicker` con `dateFilter`, `min = fechaMinimaCurse` del BFF | requerida, entre hoy y hoy + 15, `fechaHabilValidator` |
   | Glosa | textarea | opcional, máximo 100 |

3. **Selector de fecha:**
   - Carga los feriados del rango `[hoy, hoy+15]` desde el BFF.
   - Deshabilita sábados, domingos y feriados.
   - Si se escribe a mano una fecha no hábil, muestra *"Debe seleccionar una fecha hábil"* y bloquea el envío.
4. **Envío:**
   - Botón deshabilitado mientras el formulario sea inválido o haya un envío en curso.
   - Si la respuesta es 201, muestra un *snackbar* "Operación N° {numero} registrada" y limpia el formulario.
5. **Errores del backend:**
   - 400 con `errores[]`: se asignan a cada campo (`setErrors`).
   - 422 y 403: mensaje global.
   - 401: redirección al login.
6. **Accesibilidad:** etiquetas asociadas, mensajes de error con `aria-live` y navegación por teclado.
7. Datos de catálogos con *signals* (`toSignal`) y estado de carga visible.

**Criterios de aceptación**
- Se cumplen los escenarios de HU-03 en la interfaz.
- No es posible enviar el formulario con datos inválidos.
- Los mensajes de error coinciden con el catálogo de la sección 4.
- La pantalla se usa sin desbordes ni scroll horizontal desde 360 px de ancho.

**Implementado en HU-03.** El E2E (`frontend/e2e/registro.spec.ts`) termina en el mensaje de éxito. Desde HU-06, el aviso ofrece "Ver detalle" a quien tiene `CONSULTAR`, y la consulta se prueba al final de `frontend/e2e/firma.spec.ts`. La fecha se escribe o elige como `dd-mm-aaaa` y se envía como `yyyy-MM-dd`, sin desfase por la zona del navegador.

**Tests**
- **Unitarios:** `rutValidator` (válidos, inválidos, DV `K`/`k`, con y sin puntos), `fechaHabilValidator` y `RutPipe`.
- **Componente** con Angular Testing Library: envío feliz, error 400 mapeado a un campo y botón deshabilitado.
- **E2E** Playwright: Ana registra una operación y ve el mensaje de éxito con el número (la consulta se prueba en `firma.spec.ts`, HU-06).

**Definition of Done:** revisión de código, lint sin errores, tests en verde en CI y captura de la pantalla incorporada a la sección 1.3.

**Ticket 3**

### TAV-DB-01 · [Base de datos] Schema `operaciones`: migraciones Flyway y datos semilla

| Campo | Valor |
|---|---|
| Tipo | Tarea técnica (base de datos) |
| Historias | HU-03, HU-04, HU-05, HU-07, HU-08 |
| Estimación | 3 SP |
| Prioridad | Alta (bloqueante para TAV-BE-03/04/05) |
| Dependencias | `db/init/01-schemas.sh` (schema y usuario `operaciones`) |

**Descripción.** Crear con Flyway, en `ms-operaciones`, las tablas `operacion`, `firma` e `historial_estado` y la tabla de ShedLock, con todas las restricciones e índices de la sección 3. Añadir semillas para el perfil `local`.

> **Avance (HU-03):** hechas `V2__operacion.sql` (con los índices) y `V3__historial_estado.sql`; la numeración empieza en V2 porque `V1__baseline.sql` ya existía. HU-04 agregó `V4__firma.sql` y la semilla `V1000__semilla_operaciones.sql`; HU-05, la semilla `V1001__semilla_liberacion.sql`; HU-08, `V5__shedlock.sql` (columnas `timestamp` en UTC, ver §3.2).
>
> **Desviaciones respecto del alcance de abajo (estado de la entrega final):**
> - Las migraciones son `V2__operacion` (con los índices), `V3__historial_estado`, `V4__firma` y `V5__shedlock`. `V1__baseline` ya existía.
> - El rol de base de datos se llama `operaciones` (`db/init/01-schemas.sh`), no `operaciones_app`.
> - Las semillas son `db/seed/V1000__semilla_operaciones.sql` (4 operaciones para la firma: 3 REGISTRADA y 1 FIRMA_PARCIAL) y `V1001__semilla_liberacion.sql` (4 FIRMADAS, una por escenario del core). No se siembran LIBERADA, RECHAZADA ni ANULADA: se generan con el E2E o a mano desde el portal.
> - ms-operaciones mapea `operacion` con JPA solo en el registro. La firma, la liberación, la consulta, la anulación y la caducidad usan `JdbcTemplate` con control de versión explícito (`UPDATE ... WHERE version = ?`, ADR-0005).
> - Los tests de restricciones son los IT de persistencia (`OperacionPersistenciaIT`) y los de cada HU. No hay un test de `EXPLAIN`.

**Alcance**
1. `db/init/01-schemas.sh` (PostgreSQL, ya creado en TEC-01):
   ```sql
   CREATE ROLE operaciones LOGIN PASSWORD :'clave';   -- DB_PASSWORD_OPERACIONES
   CREATE SCHEMA operaciones AUTHORIZATION operaciones;
   -- y REVOKE ALL ON SCHEMA public FROM PUBLIC (una vez)
   ```
2. `V1__crear_operacion.sql`:
   - Tabla `operacion` con los tipos y CHECK de la sección 3.2.
   - `numero bigint GENERATED ALWAYS AS IDENTITY (START WITH 1000)`.
   - `UNIQUE(numero)`.
   - `version integer NOT NULL DEFAULT 0`.
3. `V2__crear_firma.sql`: tabla `firma`, con FK a `operacion(id) ON DELETE RESTRICT` y `UNIQUE (operacion_id, usuario_id)`.
4. `V3__crear_historial_estado.sql`: tabla `historial_estado`, con FK e índice `(operacion_id, ocurrido_en)`.
5. `V4__indices.sql`:
   - `idx_operacion_empresa_estado (empresa_id, estado)`
   - `idx_operacion_curse_estado (fecha_curse, estado)`
   - `idx_operacion_estado_cargo (estado_cargo) WHERE estado_cargo IN ('PENDIENTE','EN_PROCESO')`
6. `V5__shedlock.sql`: tabla estándar de ShedLock.
7. `db/seed/R__seed_operaciones_local.sql` (solo perfil `local`, `spring.flyway.locations` condicional), con operaciones de demo en distintos estados:
   - 2 REGISTRADA
   - 1 FIRMA_PARCIAL (firmada por Carla)
   - 2 FIRMADA (una de hoy y una futura)
   - 1 LIBERADA
   - 1 RECHAZADA
   - 1 ANULADA

   Cada operación con su historial coherente. Fechas relativas a `CURRENT_DATE`, ajustadas a día hábil.
8. Mapeo JPA: entidades con `@Version` y enums como `@Enumerated(STRING)`, alineados con los CHECK.

**Criterios de aceptación**
- `docker compose up` crea el schema desde cero sin errores, y `flyway validate` pasa.
- Insertar `monto = 0`, un estado fuera del catálogo o una firma duplicada falla por restricción.
- El usuario `operaciones_app` no puede leer otros schemas.
- `EXPLAIN` de la consulta de la bandeja `(empresa_id, estado)` usa `idx_operacion_empresa_estado`.
- Las semillas solo se cargan con los perfiles `local` o `demo`.

**Tests**
- Test de integración con Testcontainers que aplica todas las migraciones y verifica las restricciones (CHECK, UNIQUE y FK) con inserciones inválidas.
- Test de repositorio que verifica el bloqueo optimista (`OptimisticLockException` al actualizar una versión obsoleta).

**Definition of Done:** migraciones revisadas, ejecución limpia en CI y diagrama de la sección 3.1 coherente con el DDL final.

---

## 7. Pull Requests

> Documenta 3 de las Pull Requests realizadas durante la ejecución del proyecto. Aquí se documentan todas las de las HU (y la del CI), en orden de merge; los PR de solo documentación (cierres de HU) no se listan.

Cada HU se desarrolla en su rama y llega a la rama de la entrega con un PR (flujo SDD de la skill `implementar-hu`: spec aprobada → código y tests → revisión adversarial → PR). Marco revisa y hace el merge.

**Pull Request 1 · [#16](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/16) · HU-01: login con RUT y contraseña, sesión y menú perfilado (+HU-02 mínima)**

- **Qué incluye:** ms-usuarios (`POST /usuarios/autenticar` con bcrypt y `GET /usuarios/{id}/empresas`), la librería común `tav-comun` (JWT interno, errores RFC 7807, correlation-id; ADR-0003), el login del BFF con cookie `TAV_SESSION` (15 min deslizantes, tope de 8 h), y en el frontend el login, los guards, los interceptores y el menú según las funcionalidades. Primera prueba E2E con Playwright.
- **Revisión:** el agente `revisor-adversarial` encontró, entre otros, el token de servicio aceptado en rutas no previstas (se pasó a *fail-closed*), un 401 de configuración que se mostraba como "clave incorrecta" (ahora 503) y la falta de correlation-id en los logs. Todo se corrigió antes del merge.
- **Merge:** 2026-12-13, en `feature/entrega-2-marco-bello`.

**Pull Request 2 · [#17](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/17) · HU-11: catálogos de feriados y bancos**

- **Qué incluye:** ms-feriados (feriados 2026–2027, regla de día hábil, caché Caffeine), ms-bancos (habilitación por servicio LBTR/TEF), y en el BFF `GET /api/v1/catalogos/feriados` y `/bancos`.
- **Decisiones de Marco:** el 31-12 como feriado bancario, dos marcas por banco (vigente y habilitado por servicio), calendario solo hasta 2027 y, al revisar el PR, el 17 de septiembre como feriado adicional.
- **Revisión:** 11 hallazgos; entre ellos, el BFF reenviaba campos internos del servicio (`instance`), el rango por defecto de feriados se cacheaba aunque depende del día, y el conversor de enums de Spring aceptaba `" LBTR "`.
- **Merge:** 2026-12-13, en `feature/entrega-2-marco-bello`.

**Pull Request 3 · [#18](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/18) · HU-12a: simulador del core de cuentas (catálogo, cargo, reversa)**

- **Qué incluye:** sim-core-cuentas con `GET /cuentas?rutTitular=`, `POST /cargos` idempotente por operación (OK, `SALDO_INSUFICIENTE`, `CUENTA_BLOQUEADA` o timeout forzado), `POST /cargos/{id}/reversa` y `GET /cargos/{id}` para la conciliación; en el BFF, `GET /api/v1/catalogos/cuentas` sin saldo ni estado.
- **Decisiones de Marco:** con timeout el cargo no se aplica; el catálogo no filtra por estado (el bloqueo lo controla el core al cargar); el saldo solo se muestra al liberar; la reversa siempre se permite; RUT sin puntos y con guion.
- **Revisión:** 10 hallazgos en la primera pasada. El principal: una reversa `NO_APLICA` podía adelantarse a un cargo en curso. Se corrigió con un bloqueo por operación (`pg_advisory_xact_lock`) y un registro de reversas sin cargo, y se comprobó por mutación que el test falla sin el bloqueo. La segunda pasada aprobó con 4 cambios menores.
- **Merge:** 2026-12-13, en `feature/entrega-2-marco-bello`.

**Pull Request 4 · [#19](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/19) · HU-03: registro de una transferencia de alto valor**

- **Qué incluye:** el primer flujo de negocio de extremo a extremo.
  - Frontend: formulario `/registro`.
  - BFF: `POST /api/v1/operaciones` con zod y `autorizar('REGISTRAR')`.
  - ms-operaciones: `POST /operaciones`, hexagonal. Valida el rango y el corte de las 16:00, el día hábil (ms-feriados), el banco LBTR (ms-bancos) y la cuenta de la empresa (sim-core-cuentas), y guarda la operación y su historial en una transacción. Migraciones `V2__operacion` y `V3__historial_estado`; el número de operación parte en 1000.
  - JWT interno: suma `empresaRut`.
  - Catálogo de feriados: suma `fechaMinimaCurse`.
- **Decisiones de Marco:**
  - desde las 16:00, la fecha de curse es el próximo día hábil y hoy da `CORTE_HORARIO`;
  - la cuenta abono no puede ser la misma cuenta cargo, aunque sí otra cuenta del mismo cliente;
  - se permiten duplicados.
- **Revisión:** dos pasadas del revisor, con 15 hallazgos corregidos o justificados en el PR. Los principales:
  - el servicio no tenía un plazo total, así que el BFF podía responder 503 con la operación ya creada. Se agregó un plazo de 3 s y un `statement_timeout` de 1 s, solo en la transacción del registro;
  - los caracteres de control provocaban un 500;
  - los timeouts de la base respondían 500 en vez de 503.
- **Merge:** 2026-12-14, en `feature/entrega-2-marco-bello`.

**Pull Request 5 · [#21](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/21) · CI: caché por servicio y reintentos ante Maven Central; bomba de tiempo en tests del BFF**

- **Origen:** Marco recibió por correo un aviso de GitHub Actions en rojo en `ms-operaciones` (merges de los PR #18 y #20). No era un fallo de código: el wrapper no pudo descargar Maven.
- **Qué incluye:**
  - Causa de fondo: Maven Central respondía **429** porque la caché de `setup-java` usaba una sola clave para toda la matriz.
  - Se pasó a una caché de dependencias por servicio y otra para la distribución del wrapper, con reintentos y `max-parallel: 3`. Las actions se actualizaron a sus versiones vigentes.
  - Al correr el PR apareció además una **bomba de tiempo** en 2 tests del BFF: firmaban el JWT con un reloj fijo y lo verificaban con la hora real. Ahora verifican con el mismo reloj.
- **Revisión:** dos pasadas del revisor, con 10 hallazgos corregidos o justificados.
- **Merge:** 2026-12-14, en `final-project-marco-bello`.

**Pull Request 6 · [#22](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/22) · HU-12b: simulador de Firmas, Sociedades y Poderes**

- **Qué incluye:**
  - sim-firmas-poderes completo: tablas `grupo_poder` y `grupo_miembro` y la semilla;
  - `POST /poderes/evaluar-firma`, sin estado, con el algoritmo de §2.2;
  - `GET /poderes/cuentas/{cuenta}`.

  Es la dependencia de HU-04.
- **Decisiones de Marco (puerta 1):**
  - los grupos se cargan en las 4 cuentas de Los Robles, para poder preparar los escenarios de HU-05;
  - Comercial Pacífico queda sin grupos;
  - `FIRMA_PARCIAL` informa el grupo pendiente, para el texto del wireframe;
  - F3 se reescribe según el algoritmo.
- **Revisión:**
  - el `analista-qa` verificó a mano los resultados esperados antes de la puerta 1;
  - el revisor encontró 10 hallazgos menores en dos pasadas. El principal: un grupo corrupto en la base respondía 500 a toda la cuenta; ahora se descarta con un WARN.
- **Merge:** 2026-12-14, en `final-project-marco-bello`.

**Pull Request 7 · [#24](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/24) · HU-10: token virtual (pantalla web)**

- **Qué incluye:**
  - ms-usuarios: TOTP RFC 6238 con el JDK, semillas cifradas con AES-256-GCM que se generan al arrancar con `local`/`demo`, `POST /usuarios/{id}/totp/validar` (ventana ±1 y antirreplay atómico, para HU-04) y `GET /usuarios/{id}/totp/actual` (solo con el perfil `demo`);
  - BFF: `GET /api/v1/token-virtual`, con sesión pero sin renovarla;
  - frontend: pantalla "Token virtual" con cuenta regresiva y renovación automática, y su opción de menú solo para apoderados.
- **Decisiones de Marco:**
  - con sesión, solo el código propio: corrige el "elegir el usuario" del readme y del issue, que proponía la IA;
  - solo para apoderados, evaluado en la empresa activa;
  - consultar el token no renueva la sesión;
  - Felipe mantiene el token: es apoderado (tipo de usuario) aunque no tenga grupos de poder, y lo necesita para llegar a `SIN_PODERES` en HU-04.
- **Revisión:** el revisor aprobó con 9 hallazgos, todos corregidos. Los principales eran tests que no podían fallar (inactivos, aleatoriedad de las semillas, logs) y que las semillas se generaban con el servidor ya escuchando.
- **Merge:** 2026-12-14, en `final-project-marco-bello`.

**Pull Request 8 · [#26](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/26) · HU-04: firma de operaciones en lote con clave dinámica**

- **Qué incluye:**
  - ms-operaciones: `POST /operaciones/firmas` (lote de 1 a 10, cada operación evaluada contra sim-firmas-poderes en su propia transacción, con bloqueo optimista y un reintento), `GET /operaciones/bandeja-firma`, tabla `firma` (V4) y semilla de 4 operaciones de Los Robles;
  - BFF: `POST /api/v1/operaciones/firmas`, que valida autorización, lote y TOTP (HU-10) antes de llamar al servicio, y `GET /api/v1/operaciones/bandeja-firma`;
  - frontend: bandeja `/firma`, diálogo de la clave dinámica y resultado por operación;
  - ADR-0004 (semilla de Flyway con `out-of-order`) y ADR-0005 (transacciones del adaptador JDBC de la firma).
- **Decisiones de Marco:**
  - no se firman operaciones con fecha de curse vencida ni las de hoy desde las 16:00, porque ya no se podrían liberar;
  - las operaciones que el usuario ya firmó no aparecen en su bandeja;
  - todos los rechazos quedan en el historial como `FIRMA_RECHAZADA`;
  - semilla de demo con fechas relativas;
  - la bandeja no filtra por los poderes del usuario: los evalúa el simulador al firmar.
- **Revisión:** la primera pasada del revisor bloqueó el PR, sobre todo por falta de evidencia: los IT y el E2E no se habían ejecutado porque Docker no estaba disponible. Señaló además dos fallas de RN-14: una caída de la base abortaba el lote entero y el lote no tenía presupuesto de tiempo. La segunda pasada aprobó sin bloqueantes. Se corrigieron 19 de los 21 hallazgos y 2 quedaron justificados. Evidencia: 123 unitarios + 106 IT, BFF 289, frontend 128 y E2E 8/8.
- **Merge:** 2026-12-15, en `final-project-marco-bello`.

**Pull Request 9 · [#28](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/28) · HU-05: liberación de operaciones en lote con cargo en el core**

- **Qué incluye:**
  - ms-operaciones: `POST /operaciones/liberaciones` (lote de 1 a 10 con presupuesto de 8 s; cada operación en su propia transacción, con la versión verificada en el `UPDATE`), cargo y reversa contra sim-core-cuentas (read de 3 s), `GET /operaciones/bandeja-liberacion` con los saldos de las cuentas de la empresa activa, y semilla V1001 con 4 operaciones FIRMADAS, una por escenario del core;
  - BFF: `POST /api/v1/operaciones/liberaciones` y `GET /api/v1/operaciones/bandeja-liberacion`, con `autorizar('LIBERAR')` y un timeout propio de 20 s;
  - frontend: bandeja `/liberacion` con los saldos como encabezado, confirmación y resultado por operación;
  - E2E del flujo completo: registro → firma → liberación.
- **Decisiones de Marco:**
  - cuando el lote agota su tiempo, las operaciones restantes no se intentan y siguen FIRMADAS;
  - los saldos de todas las cuentas de la empresa van al inicio del panel, como título, con la etiqueta "Bloqueada";
  - las fechas se tratan igual que en la firma: las vencidas se ocultan y las de hoy desde las 16:00 se muestran deshabilitadas;
  - si la reversa falla, la operación queda RECHAZADA con el cargo `EN_PROCESO`; tras un timeout del core el cargo queda siempre `REVERSADO`;
  - los rechazos que no cambian la operación no dejan evento en el historial;
  - tras la revisión, el mensaje "Resultado del cargo en verificación, no reintente" cuando el cargo queda `EN_PROCESO`.
- **Revisión:** el revisor aprobó con cambios y 13 hallazgos. Se corrigieron 7, Marco decidió 2 (entre ellos el mensaje del cargo indeterminado) y 4 quedaron justificados en el PR. El CI destapó que las IT de semillas dependían del orden de ejecución: un `@BeforeEach` redefinido sin su anotación no se ejecutaba. Evidencia: 183 unitarios + 158 IT, BFF 323, frontend 141 y E2E 9/9 (rama de cargo programado).
- **Merge:** 2026-12-15, en `final-project-marco-bello`.

**Pull Request 10 · [#31](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/31) · HU-06: consulta de operaciones con filtros, detalle e historial**

- **Qué incluye:**
  - ms-operaciones: `GET /operaciones` (empresa activa, número descendente, filtros por estado y fecha de curse con rango ≤ 366 días, paginado; conteo y página con `REPEATABLE_READ`), `GET /operaciones/{id}` (firmas e historial completo; otra empresa o id no UUID → 404) y la cabecera `Location` del registro;
  - ms-usuarios: `GET /empresas/{empresaId}/usuarios` (solo la empresa activa con `CONSULTAR`, incluye usuarios inactivos);
  - BFF: `GET /api/v1/operaciones` y `GET /api/v1/operaciones/{id}`, que compone el detalle con el nombre y el RUT de cada usuario y se degrada sin nombres si ms-usuarios falla;
  - frontend: `/consulta` (filtros en la URL, paginador) y `/consulta/:id` (datos, firmas, liberación e historial); el aviso del registro ofrece "Ver detalle";
  - E2E: la consulta al final de la firma conjunta (`firma.spec.ts`).
- **Decisiones de Marco:**
  - el filtro de fechas es por fecha de curse (solo desde o solo hasta vale) y sin filtros se listan todas;
  - cada paso muestra nombre y RUT;
  - el historial es la bitácora completa, incluidas las firmas rechazadas;
  - la consulta muestra las cuentas completas (*"no es necesario enmascarar"*), lo que corrigió el texto del issue #11; los logs y las bandejas siguen enmascarando.
- **Revisión:** el revisor aprobó con cambios y 8 hallazgos, todos corregidos con su test. Los dos importantes: el detalle decía "Liberada" en una operación FIRMADA con el cargo en verificación (ahora "Intento de liberación"), y el frontend no validaba el tope de 366 días, lo que dejaba "Reintentar" en bucle. Evidencia: ms-operaciones 214 unitarios + 180 IT, ms-usuarios 88 + 57, BFF 363, frontend 166 y E2E 9/9.
- **Merge:** 2026-12-16, en `final-project-marco-bello`.

**Pull Request 11 · [#33](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/33) · HU-07: anular operación desde el detalle**

- **Qué incluye:**
  - ms-operaciones: `POST /operaciones/{id}/anulacion`. Anula una operación REGISTRADA, FIRMA_PARCIAL o FIRMADA con el cargo `SIN_CARGO` y la fecha de curse desde hoy, sin corte horario, y deja el evento `ANULACION`. Lo que no se puede anular responde 409 `ESTADO_INVALIDO` con el motivo. Guarda con control de versión y un `UPDATE` defensivo, y ante un conflicto relee una vez;
  - BFF: `POST /api/v1/operaciones/{id}/anulacion`. Exige `ANULAR` antes de validar el UUID y reenvía el 403, el 404 y el 409;
  - frontend: botón "Anular operación" en el detalle, con un diálogo de confirmación accesible, un aviso al anular y la recarga del detalle;
  - E2E: `anulacion.spec.ts` (Ana registra, cancela, anula y ve la anulación en el historial).
- **Decisiones de Marco:**
  - el 409 para `ESTADO_INVALIDO` (corrige el 422 del issue #12);
  - sin motivo;
  - no se anulan las vencidas;
  - anula cualquier usuario con `ANULAR`;
  - una LIBERADA con el cargo PENDIENTE no se anula: *"si el proceso que debe procesar el cargo no se ejecuta, esa operacion va a quedar en estado liberada y al fin del dia será caducada"*, lo que deja una nota para HU-08 en F7;
  - la anulación se ve solo en el historial.
- **Revisión:** el revisor aprobó con cambios y 7 hallazgos. Se corrigieron 6: RN-20 y el diagrama de estados con sus condiciones; un IT nuevo en el que una firma gana la carrera y la anulación relee y anula igual; la comprobación del `FIRMA_RECHAZADA` de una firma tardía; `aria-describedby` y el foco del diálogo; un párrafo de §4; y el test del servicio del frontend. El séptimo ya estaba cubierto. Evidencia: ms-operaciones 276 unitarios + 207 IT, BFF 375, frontend 190 y E2E 10/10. El E2E de liberación corrió por la rama de cargo inmediato.
- **Merge:** 2026-12-16, en `final-project-marco-bello`.

**Pull Request 12 · [#35](https://github.com/marco-bs-07/AI4Devs-finalproject/pull/35) · HU-08: caducidad automática a las 23:30**

- **Qué incluye:**
  - ms-operaciones: `CaducidadJob` con `@Scheduled` a las 23:30 de America/Santiago y ShedLock 6.11 (tabla `operaciones.shedlock`, migración V5). Caducan las REGISTRADA, FIRMA_PARCIAL y FIRMADA sin cargo con fecha de curse hoy o anterior, y las LIBERADA con el cargo `PENDIENTE`: su cargo pasa a `SIN_CARGO` y el evento `CADUCIDAD` lleva `CARGO_NO_EJECUTADO`. Usa una transacción por operación con control de versión y un `UPDATE` defensivo; ante un conflicto relee una vez, y una falla en una operación no detiene a las demás;
  - frontend: la etiqueta "Cargo no ejecutado" en el historial;
  - sin endpoints nuevos ni cambios en el BFF.
- **Decisiones de Marco:**
  - también caducan las LIBERADA con el cargo PENDIENTE (D5 de HU-07, reconfirmada) y su cargo pasa a `SIN_CARGO`;
  - una FIRMADA con el cargo `EN_PROCESO` no caduca: queda para la conciliación;
  - caducan las rezagadas, sin límite de antigüedad (corrige el "solo fecha = hoy" del issue #13);
  - el cron adelantado se acepta solo para la demo, sin una regla que lo impida;
  - después de la caducidad, la anulación responde 409 "La operación está Caducada y no se puede anular".
- **Revisión:** el revisor aprobó con cambios y 8 hallazgos, todos corregidos: un IT que comprueba que Spring programa el job; el test de las 23:30 repetidas de abril con instantes exactos; un IT en el que la caducidad gana y la firma responde `ESTADO_INVALIDO`; la comprobación exacta de `liberada_en`; el diagrama de componentes; el comando de la demo en §2.4; el renombre a `tav.jobs.habilitados`; y un `statement_timeout` propio para la lectura de candidatas. Evidencia: ms-operaciones 431 unitarios + 229 IT, frontend 191 y E2E 10/10. En el stack real, con dos instancias extra y el cron cada minuto, corrió una sola.
- **Merge:** 2026-12-16, en `final-project-marco-bello`.
