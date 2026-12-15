# ADR-0005 · Transacción por método en el adaptador JDBC de la firma

- **Estado:** aceptada
- **Fecha:** 2026-12-15
- **Decide:** Marco Bello (con apoyo de Claude Code), a partir de la revisión adversarial de HU-04

## Contexto
`services/CLAUDE.md` establece que las transacciones se declaran en el caso de uso (`@Transactional` solo en `application`) o con `TransactionTemplate`, y pide `@Version` en `operacion`.

La firma en lote (HU-04, RN-14) necesita que **cada operación del lote** sea independiente: un conflicto de versión, una violación del UNIQUE `(operacion_id, usuario_id)` o una falla de la base en una operación no puede deshacer las demás. Además, un rechazo se registra en el historial en una transacción aparte del intento que falló. `FirmarLoteUseCase` es un POJO sin Spring.

## Decisión
- `FirmaRepositoryAdapter` (`infrastructure.persistence`, JDBC) declara `@Transactional` **por método del puerto**: `buscar`, `guardarFirma`, `registrarEvento` y `bandejaFirma` son cada uno una transacción corta.
- El bloqueo optimista va en el SQL: `UPDATE operacion SET ..., version = <leída + 1> WHERE id = ? AND version = <leída>`. Si no actualiza ninguna fila, se lanza `ConflictoDeVersionException`. Es la misma columna `version` que usa `@Version` en la entidad JPA de HU-03, así que ambos caminos se excluyen entre sí.
- La excepción se limita a este adaptador. El resto del servicio sigue la regla general.

## Alternativas consideradas
- **`TransactionTemplate` con `REQUIRES_NEW` en `config`, envolviendo cada operación:** respeta la regla al pie de la letra, pero mete en una sola transacción la llamada al simulador (hasta 2 s) junto con las escrituras, y obliga a pasar el template al caso de uso o a crear un decorador. Se descarta por costo y porque alarga las transacciones.
- **JPA con `@Version` en una `FirmaJpaEntity`:** la consulta de la bandeja (`NOT EXISTS` sobre `firma`) y el UPDATE condicional quedan más claros en SQL (spec HU-04, decisión 8).

## Consecuencias
- Hay dos patrones de transacción para el agregado `Operacion`: JPA con `@Version` (registro) y JDBC con versión en el SQL (firma). Los dos incrementan la misma columna `version`, así que un registro y una firma concurrentes no se pisan.
- HU-05 (liberación) debe elegir uno de los dos de forma explícita. Lo recomendable es el de la firma, por la misma razón del lote.
- `FirmaConcurrenciaIT` cubre la carrera de dos firmas.
