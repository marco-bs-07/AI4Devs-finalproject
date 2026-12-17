# ADR-0001 · Recortes de alcance para las entregas 2 y final

- **Estado:** aceptada
- **Fecha:** 2026-12-13
- **Decide:** Marco Bello (con apoyo de Claude Code)

## Contexto
Con la prórroga, las entregas 2 y final se completan en la semana del 14-12-2026, idealmente antes del 18-12. Hay disponibilidad de tardes. El readme (etapa de definición) describe un alcance mayor que el que cabe en ese plazo.

## Decisión
| # | Recorte | Sustituto |
|---|---|---|
| 1 | Tests de contrato con Pact / Spring Cloud Contract | Stubs WireMock fieles al contrato del readme §2.2 en los tests de integración |
| 2 | HU-09 (job de cargo programado a las 08:00) | Solo si sobra tiempo; si no, se documenta como pendiente |
| 3 | CSRF double-submit, rate limiting, bloqueo por intentos y Dependabot | `SameSite=Strict` en la cookie de sesión; el resto queda documentado como mejora |
| 4 | CLI del token virtual | Solo la pantalla web `/token-virtual` |
| 5 | E2E en CI | El E2E (Playwright) se corre en local. El CI ejecuta build + tests unitarios e integración |

HU-08 (caducidad a las 23:30) **sí entra**.

**Must-have de la entrega final:**
- login y selección de empresa (HU-01, HU-02);
- registro (HU-03);
- firma con TOTP (HU-04 + HU-10 web);
- liberación (HU-05);
- consulta y anulación (HU-06, HU-07).

**Entrega 2:** HU-01 + HU-02 mínima (la empresa activa es la primera) + HU-03.

## Alternativas consideradas
- Mantener el alcance completo: inviable en el plazo.
- Recortar funcionalidades must-have: no, porque la entrega final exige de 3 a 5 operativas, y el flujo registro → firma → liberación es el núcleo del producto.

## Consecuencias
- El readme debe reflejar estos recortes (§1.4, §2.4, §2.5, §2.6) antes de la entrega final.
- Menor garantía frente a la evolución de los contratos entre servicios: se mitiga con stubs revisados en cada PR.

## Adenda (2026-12-16): cierre de la entrega final
- **Recorte 2, resuelto:** HU-09 queda **fuera** de la entrega final (decisión de Marco). Las operaciones liberadas con fecha futura quedan LIBERADA con el cargo `PENDIENTE`. Si llega su fecha de curse sin cargo, la caducidad de las 23:30 (HU-08) las deja en CADUCADA con el detalle `CARGO_NO_EJECUTADO`, así que no quedan liberadas indefinidamente. El evento `CARGO_PROGRAMADO` queda reservado.
- La conciliación de cargos tampoco se construye (no tenía HU en estas entregas). Una FIRMADA con el cargo `EN_PROCESO` queda así hasta una conciliación futura (riesgo documentado en HU-05 y HU-08).
- **HU-02 queda mínima también en la final** (decisión de Marco): menú perfilado y la primera empresa por razón social como empresa activa, sin selector ni cambio de empresa. Ya hay 7 HU operativas de punta a punta (HU-03 a HU-08 y HU-10), más que las 3 a 5 que se exigen.
