# ADR-0004 · Semilla de Flyway con número alto y `out-of-order`

- **Estado:** aceptada
- **Fecha:** 2026-12-15
- **Decide:** Marco Bello (con apoyo de Claude Code), a partir de la revisión adversarial de HU-04

## Contexto
Los datos semilla de cada servicio viven en `db/seed/V1000__semilla_*.sql` y solo se cargan con los perfiles `local` y `demo` (`spring.flyway.locations` agrega `classpath:db/seed`). Se usa una versión alta para que la semilla corra después del esquema.

Con la configuración por defecto, Flyway falla en `validate` cuando encuentra una migración resuelta con una versión **menor** que la última aplicada. Si un volumen ya tiene aplicadas V4 y V1000 y una HU posterior agrega `V5__*.sql`, el servicio no arranca (`Detected resolved migration not applied to database: 5`) hasta hacer `docker compose down -v`.

## Decisión
En los perfiles `local` y `demo` de los 6 servicios se activa `spring.flyway.out-of-order: true`. Las migraciones nuevas se aplican aunque su versión sea menor que la de la semilla. El perfil por defecto (sin semilla) y los tests no cambian.

## Alternativas consideradas
- **Migraciones repetibles `R__*.sql` o un callback `afterMigrate`:** se ejecutan siempre después de las versionadas, pero obligan a que la semilla sea idempotente (`ON CONFLICT`) y se vuelven a ejecutar cada vez que cambia el archivo. Hay que reescribir 5 semillas que ya funcionan, y no hay plazo para eso.
- **Renumerar la semilla en cada HU:** es frágil y depende de que nadie lo olvide.
- **Documentar que siempre se haga `down -v`:** pierde los datos de la demo y es justo el error que se quiere evitar.

## Consecuencias
- Una migración nueva puede aplicarse sobre datos semilla ya cargados. Debe ser compatible con ellos, por ejemplo con columnas nuevas nullable o con valor por defecto (algo que ya exige el esquema).
- Las semillas nuevas de una HU (por ejemplo, la liberación en HU-05) usan V1001, V1002, etc.
