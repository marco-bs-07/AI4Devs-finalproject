---
name: registrar-prompt
description: Registra en prompts.md un prompt clave de Marco (literal) en la sección y fase que corresponda, junto con el criterio humano aplicado sobre el output de la IA. Úsala al cerrar una HU, cuando Marco corrija un resultado de la IA o cuando pida "registra este prompt".
---

# registrar-prompt

`prompts.md` es entregable y se evalúa ("criterio y evolución en el uso de la IA"). La Lección 1 exige:
- herramientas y modelos;
- contexto avanzado (skills, CLAUDE.md, subagentes);
- 3 a 5 prompts clave por fase;
- **criterio humano**: los ajustes manuales sobre el output.

## Reglas
1. **Literal.** El prompt se copia tal cual lo escribió Marco, con faltas incluidas, dentro de un bloque ```text.
   - Nunca se reescribe ni se "mejora".
   - Si no se tiene el texto literal, se pide a Marco. Sus prompts de la etapa 2 los guarda él fuera del repo.
2. **Máximo 3 por sección.** Si la sección ya tiene 3, proponer a Marco cuál reemplazar. No se agrega un cuarto.
3. **Ubicación:**
   - en la sección del readme a la que afectó (1–7);
   - si es de desarrollo, en la sección de la fase: especificación, código, tests, revisión o despliegue;
   - mantener el índice al día.
4. **Formato de cada entrada:**
   ```markdown
   **Prompt N:** <propósito en una línea>

   ```text
   <prompt literal>
   ```

   **Resultado:** <qué produjo la IA, 1–2 líneas>.
   **Criterio humano:** <qué corrigió, rechazó o decidió Marco y por qué>. (Si no hubo ajustes, decirlo.)
   ```
5. **Contexto avanzado:** si el prompt usó una skill, un agente o un hook del harness, nombrarlo. Ejemplo: "vía skill `implementar-hu`, revisión con `revisor-adversarial`".
6. No inventar el criterio humano. Si no está claro qué corrigió Marco, preguntárselo.
7. Commit aparte: `docs(prompts): registra prompt de <tema>`.
