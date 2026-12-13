# CLAUDE.md — Transferencias de Alto Valor (Banco Austral)

Reglas para cualquier agente que trabaje en este repo. Cada capa tiene su propio CLAUDE.md con sus convenciones (`frontend/`, `bff/` y `services/`).

## Qué es
Simulación del flujo TEF LBTR de banca empresas: **registro → firma (TOTP) → liberación**. Monorepo con:
- Angular 20
- BFF en Node 22/Express/TS
- 6 servicios Java 25 / Spring Boot 3.5 (4 de negocio y 2 simuladores)
- PostgreSQL 17

Despliegue solo local con docker-compose. Los datos son ficticios.

## Fuente de verdad
- **`readme.md` es la especificación.** Reglas de negocio (RN-xx), HU, API (§4), modelo de datos (§3), arquitectura (§2) y seguridad (§2.5).
- Si el código y el readme no coinciden, **se para y se pregunta**. No se "arregla" ninguno de los dos por cuenta propia.
- Si una decisión cambia la especificación, el readme se actualiza en el mismo PR.
- El readme tiene que reflejar **exactamente** lo construido (exigencia de la entrega final). Todo recorte o desviación se documenta ahí.
- Las decisiones técnicas que no estén en el readme se registran como ADR en `docs/adr/NNNN-titulo.md`.

## Recortes vigentes (ADR-0001, aprobados el 2026-12-13)
Estos recortes mandan sobre lo que dice el readme hasta que se actualice:
- **Sin Pact ni Spring Cloud Contract.** Los contratos entre servicios se prueban con WireMock en los tests de integración.
- **Sin** CSRF double-submit, rate limiting, bloqueo por intentos ni Dependabot.
- Token virtual **solo web**, sin CLI (`tools/token-virtual` no se construye).
- HU-09 (cargo programado) **solo si sobra tiempo**.
- CI solo con build y tests unitarios/integración. El E2E (Playwright) se corre en local.

## Idioma y nombres
- **Dominio en español:** entidades, casos de uso, endpoints, columnas, códigos de error y mensajes de UI. Ejemplos: `Operacion`, `FirmarLoteUseCase`, `POST /operaciones/firmas`, `FIRMA_DUPLICADA`.
- **Términos técnicos en inglés:** `Controller`, `UseCase`, `Port`, `Adapter`, `Repository`, `Request`/`Response`, `service`, `guard`.
- Commits, PRs, issues y comentarios en español.

## Estructura (readme §2.3)
```
frontend/   bff/   services/{ms-usuarios,ms-operaciones,ms-feriados,ms-bancos,sim-firmas-poderes,sim-core-cuentas}
db/init/    scripts/    docs/{adr,specs,openapi}/    docker-compose*.yml    .github/    .claude/
```
No se crean carpetas de nivel superior nuevas sin un ADR.

## Comandos

| Qué | Comando |
|---|---|
| Variables locales (una vez) | `./scripts/generar-env.sh` |
| Levantar todo | `docker compose up -d --build` y después `docker compose ps` (todo `healthy`); portal en `http://localhost:4200` |
| Reiniciar datos | `docker compose down -v` |
| Tests Java | `cd services && ./mvnw verify` (todos) o `./mvnw -pl <svc> -am verify` (uno) |
| Tests del BFF | `cd bff && npm test` |
| Tests del frontend | `cd frontend && npm test` |
| E2E | `cd frontend && npm run e2e` (Playwright, con el stack levantado) |

## Flujo de trabajo
- **Una HU = un issue de GitHub = una rama = un PR.** Se trabaja con la skill `implementar-hu`.
- Ramas:
  - De HU: `hu-NN-descripcion-corta`, que sale de la rama de la entrega vigente.
  - De entrega: `feature/entrega-2-marco-bello` y después `final-project-marco-bello`.
- El PR va **contra la rama de la entrega vigente, nunca contra `main`**.
- **Nunca se abre un PR ni se hace push al repo de LIDR.** `gh` apunta al fork `marco-bs-07/AI4Devs-finalproject`.
- **Marco hace el merge.** El agente nunca mergea, nunca hace force-push a ramas compartidas y nunca reescribe historia publicada.
- Commits pequeños y en español, con prefijo de tipo: `feat(ms-operaciones): firma en lote`.

## Reglas de verificación (no negociables)
1. **No se declara nada "hecho" sin evidencia ejecutada.** Hay que correr los tests de lo tocado y pegar el resumen del resultado. "Debería funcionar" no cuenta.
2. Cada criterio de aceptación de la HU queda cubierto por al menos un test. En el PR se incluye una tabla de criterio → test.
3. Si un test falla, se informa tal cual. No se desactivan tests, no se ponen `@Disabled`/`skip` y no se baja la cobertura para pasar.
4. Antes de abrir el PR se ejecuta el agente `revisor-adversarial`. Sus hallazgos se corrigen o se justifican por escrito en el PR.
5. Cualquier cambio en la API de un servicio actualiza su OpenAPI y el readme §4.

## Reglas de dominio transversales
- La **hora es de Chile** (`America/Santiago`). En Java, el reloj siempre se inyecta (`Clock`); nunca `LocalDateTime.now()` directo. En el BFF, igual (función `now()` inyectable).
- **Montos** en pesos enteros (`long` / `BIGINT`). Nunca `double`.
- El **RUT** se valida con módulo 11 en el frontend, el BFF y el dominio (value object `Rut`).
- La **autorización** se valida en el BFF **y** en el microservicio. Nunca se confía en el frontend.

## Seguridad
- **Nunca** se leen, editan ni commitean `.env` ni secretos. Solo se versiona `.env.example`, con las variables vacías.
- No se registran en logs contraseñas, TOTP, JWT ni números de cuenta completos (se enmascaran: `****3344`).

## Documentación del uso de IA
- `prompts.md` es entregable. Los prompts clave por fase se registran con la skill `registrar-prompt`, incluyendo el **criterio humano**: qué corrigió Marco del output de la IA.
- El contexto personal del proyecto vive fuera del repo; no se copia aquí.

## Harness disponible
| Tipo | Nombre | Para qué |
|---|---|---|
| Skill | `implementar-hu` | Flujo SDD completo de una HU: spec → arquitectura → código + tests → revisión → PR |
| Skill | `nuevo-microservicio` | Scaffold de un servicio Spring Boot hexagonal conectado a compose |
| Skill | `registrar-prompt` | Añadir un prompt a `prompts.md` con su criterio humano |
| Skill | `cerrar-entrega` | Checklist de la entrega 2 o final antes de crear la rama/Typeform |
| Agente | `revisor-adversarial` | Revisión crítica del diff contra la spec, el readme y estas reglas |
| Agente | `analista-qa` | Deriva casos de prueba desde los Gherkin y detecta huecos de cobertura |
