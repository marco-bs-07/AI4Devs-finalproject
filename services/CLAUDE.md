# CLAUDE.md — services/ (Java 25 + Spring Boot 3.5)

Complementa el CLAUDE.md raíz. Aplica a los 6 servicios de `services/`. Para crear uno nuevo: skill `nuevo-microservicio`.

## Build
- Multi-módulo Maven: `services/pom.xml` es el parent (hereda de `spring-boot-starter-parent` 3.5.x, Java 25).
- Hay un solo Maven Wrapper, en `services/`.
- Un servicio: `cd services && ./mvnw -pl <svc> -am verify`. Todos: `./mvnw verify`.
- `*Test` = unitarios (Surefire). `*IT` = integración (Failsafe, con Testcontainers y Docker).

## Arquitectura hexagonal (obligatoria)
Paquete raíz `cl.bancoaustral.tav.<servicio>` (sin guiones: `msoperaciones`, `simcorecuentas`…).

| Paquete | Contiene | Puede depender de |
|---|---|---|
| `domain` | Entidades, value objects (`Rut`, `Monto`, `FechaCurse`), reglas, excepciones de dominio | Nada: solo JDK. **Sin Spring, JPA ni Jackson** |
| `application` | Casos de uso (`XxxUseCase`), puertos `port.in` / `port.out` | `domain` |
| `infrastructure.web` | `@RestController`, DTOs `XxxRequest`/`XxxResponse`, `@RestControllerAdvice` | `application` |
| `infrastructure.persistence` | `@Entity` JPA (`XxxJpaEntity`), repositorios Spring Data, adaptadores de puertos | `application`, `domain` |
| `infrastructure.client` | Adaptadores REST a otros servicios (`XxxRestAdapter`) | `application`, `domain` |
| `infrastructure.config` | Beans (`Clock`, `RestClient`, seguridad) | todo |
| `infrastructure.scheduling` | Jobs `@Scheduled` + ShedLock (solo ms-operaciones) | `application` |

- Las entidades de dominio **no** son las entidades JPA. Se mapean en el adaptador.
- Los casos de uso son POJOs y se registran como beans en `config`. Las transacciones se declaran en el caso de uso (`@Transactional` permitido solo en `application`) o con `TransactionTemplate`.

## Convenciones Java
- Records para DTOs, value objects y comandos. **Sin Lombok.**
- Montos en `long` (pesos). Fechas con `LocalDate`/`Instant` y el `Clock` inyectado. Nunca `now()` sin `Clock`.
- Inyección por constructor. Sin `@Autowired` en campos.
- Validación con Bean Validation en los DTOs **y** invariantes en el dominio (los value objects se validan en su constructor).
- Logs con SLF4J, estructurados. El `correlation-id` viene del header `X-Correlation-Id` y va al MDC (lo hace `FiltroCorrelationId` de `tav-comun`; patrón `logging.pattern.correlation`). Nunca se loguean secretos, TOTP ni cuentas completas.

## API y errores
- Rutas y payloads exactamente como en readme §2.2 (internos) y §4.
- Errores en **RFC 7807** (`application/problem+json`, readme §4): `ProblemDetail` de Spring con las propiedades extra `codigo` (código de negocio, por ejemplo `FECHA_NO_HABIL`) y `errores[]` (`{campo, codigo}`) para las validaciones. Se mapean en el `@RestControllerAdvice`.
- Los servicios solo aceptan peticiones con un **JWT interno** válido (`Authorization: Bearer`), emitido por el BFF. Lo valida la librería común **`tav-comun`** (ADR-0003), que todos los servicios declaran como dependencia: su autoconfiguración registra el filtro y un resolver que inyecta `ContextoUsuario` (`{usuarioId, rut, empresaId, empresaRut, tipo, funcionalidades}`) como parámetro del controller.
  - El token de servicio del BFF (`sub=bff`) es fail-closed: solo vale en las rutas listadas en `tav.seguridad.jwt-interno.rutas-token-servicio` (hoy solo `POST /usuarios/autenticar`, en ms-usuarios). Un endpoint nuevo que necesite el token de servicio se agrega a esa lista explícitamente.
  - Los errores comunes (`ErrorApi`, `Problemas`, `ManejadorErroresComun`) también vienen de `tav-comun`. Cada servicio agrega sus propios `@RestControllerAdvice`, con más prioridad.
  - Rutas sin token: solo `/actuator/health`, `/actuator/health/liveness` y `/actuator/health/readiness`, por coincidencia exacta.
- La autorización por funcionalidad **se vuelve a validar** en el servicio.
- springdoc activo, con anotaciones `@Operation` en los endpoints nuevos.

## Persistencia
- Flyway: `db/migration/V<n>__<descripcion_snake>.sql`; las semillas van en `db/seed/` (solo perfiles `local`/`demo`).
- **Nunca** se edita una migración ya mergeada: se crea una nueva.
- `ddl-auto: validate`. Cada servicio usa solo su schema.
- Bloqueo optimista (`@Version`) en los agregados que se modifican concurrentemente (`operacion`).

## Clientes REST
- Spring `RestClient` con **timeout explícito**: connect 1 s, read 2 s (3 s para el core, según §2.1).
- Los errores y timeouts se traducen a excepciones de puerto. El dominio no ve excepciones HTTP.
- Propagan `X-Correlation-Id` y el JWT interno.

## Tests
- **Dominio:** JUnit 5 + AssertJ, sin Spring y con `Clock.fixed(...)`. Cada RN-xx tiene un test con nombre explícito (`rechazaFechaCursePosteriorAHoyMas15`).
- **Integración:** `@SpringBootTest` + Testcontainers PostgreSQL 17 (contenedor compartido por clase base) + WireMock para los servicios externos.
  - Los stubs de WireMock reproducen el contrato del readme §2.2 (sustituyen a Pact, según los recortes).
- Sin `Thread.sleep` ni hora real en los tests.
