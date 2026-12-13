---
name: cerrar-entrega
description: Verifica el checklist oficial de cierre de la entrega 2 o de la entrega final (Lecciones 2 y 3 del máster) con evidencia ejecutada, y prepara la rama de entrega. Úsala cuando se diga "cerrar la entrega", "preparar la entrega 2" o "preparar la entrega final".
---

# cerrar-entrega

Argumento: `2` o `final`.
La entrega formal = **rama + Typeform**. No hay PR. **El Typeform lo envía Marco**, nunca el agente.

## Checklist literal: Entrega 2 (Lección 2)
- [ ] Tu repositorio contiene los archivos Readme.md y Prompts.md actualizados (y lo de la Entrega 1).
- [ ] El código incluye los scaffolds principales (Frontend, Backend y BD conectados o su equivalente).
- [ ] El flujo principal está parcialmente operativo: al menos una funcionalidad funciona de extremo a extremo (ya hace algo real).
- [ ] Usas solo credenciales de prueba y no hay secretos en el repositorio (.env.example en su lugar).
- [ ] La rama tiene la nomenclatura exacta: feature/entrega-2-[TUS_INICIALES].
- [ ] Si tu repositorio es privado (Opción A), ya diste acceso de lectura a la cuenta de GitHub LIDR-AI4Devs.
- [ ] Enviaste el formulario de Typeform con el link de la rama, usando el mismo correo del calendario de formación.

## Checklist literal: Entrega final (Lección 3)
- [ ] El Readme.md está completo, actualizado e incluye credenciales de prueba y pasos de verificación.
- [ ] El Prompts.md documenta tu uso de IA de forma clara y representativa (herramientas, modelos, contexto, 3 a 5 prompts clave y criterio humano).
- [ ] El código incluye entre 3 y 5 funcionalidades must-have operativas y la suite de tests requerida (unitarios, integración, E2E).
- [ ] Tengo evidencia de funcionamiento lista (URL, video o acceso al repo con credenciales).
- [ ] Uso solo credenciales de prueba y no hay secretos en el repositorio.
- [ ] La rama tiene el formato correcto: final-project-[TUS_INICIALES].
- [ ] Si mi repositorio es privado (Opción A), LIDR-AI4Devs tiene acceso de lectura.
- [ ] Envié el formulario de Typeform con el link de la rama final y el correo del calendario de formación.

Además, para la final: el readme refleja **exactamente** la arquitectura, los tickets y el stack construidos.

## Cómo verificar cada punto (con evidencia, no de memoria)
1. **Clon limpio:**
   - clonar la rama en `/tmp` (o en el scratchpad);
   - `cp .env.example .env` y rellenar las variables según el readme §1.4;
   - `docker compose up -d --build`;
   - todo `healthy` siguiendo **solo** los pasos del readme.
   Si un paso del readme falla o falta, es un hallazgo.
2. **Funcionalidad de extremo a extremo:**
   - recorrer los escenarios felices con las credenciales semilla del readme;
   - en la final, correr el E2E de Playwright.
3. **Tests:** correr todas las suites y pegar los totales (pasan / fallan / omitidos).
4. **Secretos:**
   - `git ls-files | grep -E 'env$' | grep -v example` debe dar vacío (redactado así para no disparar el hook `proteger-secretos`);
   - buscar patrones de claves en el diff completo de la rama (`git log -p` con `grep -iE 'secret|password|api[_-]?key'`) y revisar cada coincidencia;
   - `.env.example` tiene las variables vacías.
5. **Readme vs. realidad:**
   - lanzar el agente `revisor-adversarial` en modo "readme": comparar §1.4, §2, §4, §5 y §6 con el código;
   - verificar que los recortes estén documentados y que la §7 liste los PRs.
6. **prompts.md:** tiene herramientas, modelos, contexto avanzado (este harness), 3 a 5 prompts por fase y criterio humano.
7. **Rama:**
   - entrega 2: `feature/entrega-2-marco-bello`;
   - final: crear `final-project-marco-bello` desde el estado más reciente.
   - Push al fork (`origin`). Verificar con `git ls-remote origin <rama>`.
8. El repo es un fork público: el acceso de LIDR **no aplica**. Confirmar la visibilidad con `gh repo view --json visibility`.

## Salida
Una tabla con cada punto (✅ / ❌ / ⏳ Marco), la evidencia y lo que falta.
- Los ❌ se corrigen o se informan.
- Terminar con la URL directa de la rama para que Marco la pegue en el Typeform: `https://github.com/marco-bs-07/AI4Devs-finalproject/tree/<rama>`.
