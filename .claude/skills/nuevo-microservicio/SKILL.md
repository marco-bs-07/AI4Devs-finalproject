---
name: nuevo-microservicio
description: Crea el scaffold de un microservicio o simulador Spring Boot 3.5 / Java 25 con arquitectura hexagonal, conectado a PostgreSQL (schema propio), con health check y registrado en docker-compose. Úsala cuando haya que crear uno de los servicios de services/ o uno nuevo.
---

# nuevo-microservicio

Argumentos: el nombre (`ms-xxx` o `sim-xxx`), el puerto interno y el schema de BD.
Los puertos están fijados en el readme §2.4:

| Servicio | Puerto | Schema |
|---|---|---|
| ms-usuarios | 8081 | usuarios |
| ms-operaciones | 8082 | operaciones |
| ms-feriados | 8083 | feriados |
| ms-bancos | 8084 | bancos |
| sim-firmas-poderes | 8085 | poderes |
| sim-core-cuentas | 8086 | core |

Si el servicio no está en esta tabla, hace falta un ADR y la aprobación de Marco antes de crearlo.

## Pasos
1. **Módulo Maven** `services/<nombre>/`:
   - `pom.xml`, cuyo parent es `services/pom.xml` (el parent hereda de `spring-boot-starter-parent` 3.5.x, con `java.version` 25).
   - Registrarlo en los `<modules>` del parent.
   - Dependencias base: `web`, `actuator`, `validation`, `data-jpa`, `flyway-core` + `flyway-database-postgresql`, `postgresql`, `springdoc-openapi-starter-webmvc-ui`.
   - Dependencias de test: `spring-boot-starter-test`, `testcontainers` (`postgresql`, `junit-jupiter`) y `wiremock-standalone` si el servicio consume otros.
2. **Paquetes** bajo `cl.bancoaustral.tav.<servicio>`:
   ```
   domain/                    # sin imports de Spring ni JPA
   application/port/in|out    # casos de uso y puertos
   infrastructure/web|persistence|client|config
   ```
   Clase principal: `<Servicio>Application`.
3. **Configuración** en `src/main/resources/application.yml`:
   - `server.port`, `spring.application.name`;
   - datasource desde variables de entorno (`DB_URL`, `DB_USER`, `DB_PASSWORD`);
   - `spring.jpa.hibernate.ddl-auto: validate`, `spring.flyway.schemas: <schema>`;
   - `management.endpoints.web.exposure.include: health,info`;
   - `spring.jackson.time-zone: America/Santiago`.

   Perfiles `local`, `demo` y `test`.
4. **Reloj:** un bean `Clock` con zona `America/Santiago` en `infrastructure/config/ClockConfig`.
5. **Migraciones:**
   - `db/migration/V1__esquema_inicial.sql` con las tablas del readme §3 que pertenezcan al servicio;
   - datos semilla en `db/seed/` vía `spring.flyway.locations` (perfiles `local`/`demo`).
6. **Errores:** `@RestControllerAdvice` que responde el formato común `{codigo, mensaje, detalle?}` (readme §4).
7. **Dockerfile** multi-stage:
   - build con `maven:3.9-eclipse-temurin-25` (contexto `services/`, para que vea el parent);
   - runtime con `eclipse-temurin:25-jre` (o distroless) y `-XX:MaxRAMPercentage=75`.
8. **docker-compose.yml:**
   - el servicio en la red `tav-net`, **sin publicar puertos**;
   - `depends_on: postgres: condition: service_healthy`;
   - healthcheck contra `/actuator/health`.
9. **db/init:** crear el schema y el usuario del servicio, con permisos solo sobre su schema.
10. **Tests mínimos:**
    - `<Servicio>ApplicationIT` con Testcontainers: el contexto levanta y Flyway aplica las migraciones;
    - un test unitario de ejemplo en `domain`.
11. **Verificación:**
    - `./mvnw -pl <nombre> -am verify` en `services/` en verde;
    - `docker compose up -d --build <nombre>` y `docker compose ps` lo muestra `healthy`.
12. Añadir el servicio a la matriz de `.github/workflows/ci.yml`.
