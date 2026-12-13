---
name: implementar-hu
description: Implementa una historia de usuario (HU-NN) de punta a punta con flujo SDD (spec → arquitectura → código + tests → verificación → revisión adversarial → PR). Úsala cuando se pida "implementar", "desarrollar" o "hacer" una HU o un issue del backlog.
---

# implementar-hu

Flujo **SDD** (Spec-Driven Development, recomendado en la Lección 2): primero especificación, después arquitectura y al final código.
Hay **un solo punto de aprobación humana obligatorio** (la puerta 1). Después el agente trabaja solo hasta dejar el PR listo para que Marco lo revise y lo mergee.

Argumento: el ID de la HU (por ejemplo `HU-01`) o el número del issue.

## Fase 0 · Contexto
1. Leer la HU en el readme §5. Si no está detallada ahí, tomar la fila del backlog y las reglas RN-xx que apliquen (§1.2.4).
2. Leer las secciones relacionadas:
   - §4 (API)
   - §3 (modelo de datos)
   - §2.2 (endpoints internos)
   - §2.5 (seguridad)
   - §2.6 (casos de prueba destacados)
3. Leer el issue de GitHub (`gh issue view <n>`) y los "Recortes vigentes" del `CLAUDE.md` raíz.
4. Revisar el estado del código. ¿Qué existe ya? ¿Qué dependencias de la HU (otras HU o servicios) faltan?
   - Si falta una dependencia bloqueante, **parar e informar**. No se implementa la dependencia "de paso".
5. Crear la rama `hu-NN-descripcion-corta` desde la rama de la entrega vigente.

## Fase 1 · Especificación técnica → `docs/specs/HU-NN-descripcion.md`
Usar esta plantilla:

```markdown
# HU-NN · Título
Issue: #n · Rama: hu-NN-... · Reglas: RN-xx

## Alcance
Qué entra y qué NO entra (incluye recortes y versiones mínimas acordadas).

## Criterios de aceptación
Los Gherkin del readme. Si la HU no los tiene, redactarlos y marcarlos como "propuestos".

## Diseño por capa
### frontend
Rutas, componentes, servicios, validaciones.
### bff
Endpoints `/api/v1/...`, middlewares, clientes, mapeo de errores.
### <microservicio>
Puertos, casos de uso, adaptadores, migraciones Flyway, datos semilla.

## Contratos
Request/response de cada endpoint nuevo o modificado (coherente con readme §4).
Códigos de error.

## Plan de tests
| Criterio / regla | Nivel (unit/integ/e2e) | Test (clase o archivo) |

## Tickets
Lista de tareas técnicas (TAV-XX-nn) en el orden de implementación.

## Dudas y supuestos
Todo lo que el readme no resuelve. Las dudas de negocio NO se suponen: se preguntan.
```

Antes de la puerta 1, lanzar el agente `analista-qa` sobre la spec para completar el plan de tests y detectar criterios sin cubrir.

## 🚦 Puerta 1 · Aprobación de Marco (obligatoria)
Presentar a Marco:
- un resumen de la spec (alcance, diseño en 5–10 líneas, plan de tests y tickets);
- las **dudas de negocio** como preguntas concretas.

**No escribir código de producción hasta tener la aprobación.** Si Marco hace observaciones, se ajusta la spec y se vuelve a presentar solo lo que cambió.
Registrar con `registrar-prompt` las correcciones relevantes que haga Marco (criterio humano).

## Fase 2 · Encaje en la arquitectura
- Verificar que el diseño respeta las reglas de la arquitectura:
  - hexagonal (`domain` sin Spring);
  - database per service;
  - el BFF como única puerta de entrada;
  - autorización por capas.
- Si hace falta una decisión no prevista en el readme (una librería nueva, un patrón distinto), escribir un ADR en `docs/adr/`.
  - Si la decisión **cambia** el readme, volver a la puerta 1.

## Fase 3 · Implementación (autónoma)
Trabajar **ticket por ticket**, en el orden de la spec. Cada ticket se cierra así:
1. Código + tests del ticket (unitarios del dominio primero y después de integración).
2. Correr los tests del módulo afectado y comprobar que están en verde.
3. Commit pequeño: `feat(<módulo>): <qué> (HU-NN)`.

Reglas:
- Seguir el CLAUDE.md de la capa que se toca.
- No ampliar el alcance. Lo que se descubra fuera de la spec se anota en "Dudas y supuestos" o en un issue nuevo.
- Si aparece un bloqueo de negocio, se deja anotado y se sigue con el resto de tickets si se puede. Si no se puede, parar.

## Fase 4 · Verificación (evidencia, no promesas)
1. Ejecutar la suite completa de cada módulo tocado.
2. Si la HU tiene flujo de UI:
   - levantar el stack (`docker compose up -d --build`);
   - comprobar que todo está `healthy`;
   - recorrer el escenario feliz (Playwright o manual con curl) y guardar la evidencia.
3. Rellenar la tabla criterio → test de la spec con su resultado real.
4. Actualizar la OpenAPI y el readme (§4, §1.4, recortes) si algo cambió.

## Fase 5 · Revisión adversarial
1. Lanzar el agente `revisor-adversarial` con el diff contra la rama de la entrega y la spec.
2. Por cada hallazgo:
   - corregirlo y volver a ejecutar los tests afectados; o
   - justificar por qué no aplica.
   Todo queda en la descripción del PR.
3. Si la revisión obligó a cambios importantes, volver a pasar el revisor una vez.

## Fase 6 · PR
1. `git push -u origin hu-NN-...`
2. `gh pr create --base <rama-entrega> --repo marco-bs-07/AI4Devs-finalproject` usando `.github/pull_request_template.md`. Debe incluir:
   - `Closes #n`;
   - el resumen y el enlace a la spec;
   - la tabla criterio → test con el resultado;
   - la evidencia (salida resumida de los tests, capturas);
   - los hallazgos del revisor y cómo se resolvieron;
   - los riesgos y pendientes.
3. Mover el issue a "En revisión" en el Project.
4. **No mergear.** Avisar a Marco con el enlace al PR.

## Fase 7 · Después del merge (cuando Marco lo confirme)
- Registrar los prompts clave de la HU en `prompts.md` (`registrar-prompt`).
- Añadir la entrada del PR en readme §7.
- Pasar a "Done" en el Project.
- Cerrar el issue a mano (`gh issue close <n> --comment "Mergeado en #<pr>"`): `Closes #n` solo cierra automáticamente si el PR se mergea en la rama por defecto (`main`), y los PR van contra la rama de la entrega.
- Recordatorio para Marco: GitHub no deja aprobar el propio PR. La revisión se deja como **Comment** y el merge se hace con "Create a merge commit".
