# ADR-0002 · Carpeta `scripts/` y Dockerfile común para los servicios Java

- **Estado:** aceptada
- **Fecha:** 2026-12-13
- **Decide:** Marco Bello (con apoyo de Claude Code)

## Contexto
Al construir los scaffolds (TEC-01, #1) surgieron dos necesidades que no estaban en la estructura del readme §2.3:
1. **Variables locales:** `.env.example` debe versionarse con las variables vacías, sin secretos. Pero el compose necesita contraseñas de BD y secretos JWT/TOTP con valores, y pedir al evaluador que invente 10 claves a mano hace frágil la instalación.
2. **Imágenes de los 6 servicios Java:** son idénticas salvo el módulo Maven que se empaqueta.

## Decisión
- Nueva carpeta de nivel superior **`scripts/`** con `generar-env.sh`:
  - crea `.env` a partir de `.env.example` con claves aleatorias solo de desarrollo (`openssl rand`);
  - nunca sobrescribe un `.env` existente.
  - El readme §1.4 lo usa como paso 2 de la instalación, y el CI lo usa para interpolar el compose.
- Un **único `services/Dockerfile`** multi-stage, parametrizado con `--build-arg SERVICIO=<módulo>`, con el contexto `services/` (necesario para ver el parent Maven).

## Alternativas consideradas
- **`cp .env.example .env` y editar a mano:** es más simple de documentar, pero propenso a errores. Además, las variables vacías hacen fallar el arranque (el compose las exige con `:?`).
- **Valores por defecto en el compose:** dejaría secretos de ejemplo versionados, lo que contradice la regla de la entrega final.
- **Un Dockerfile por servicio:** 6 copias idénticas que mantener.

## Consecuencias
- Requisito nuevo en la instalación: `bash` + `openssl` (en Windows: WSL o Git Bash). Ya está documentado en el readme §1.4.
- El readme §2.3 y el CLAUDE.md raíz incluyen `scripts/`.
- Si se regenera `.env`, hay que borrar el volumen (`docker compose down -v`), porque las contraseñas de BD se fijan al crearlo.
