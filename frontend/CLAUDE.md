# CLAUDE.md — frontend/ (Angular 20)

Complementa el CLAUDE.md raíz. El frontend **solo habla con el BFF** (`/api/v1/...`) y nunca con los microservicios.

## Comandos
- `npm start` (dev server con proxy `/api` → BFF en `localhost:3000`), `npm run build`, `npm test`, `npm run e2e` (Playwright, con el stack levantado).
- En Docker: build de producción servido por `nginx:alpine`. `nginx.conf` redirige `/api` a `bff:3000`.

## Estructura (readme §2.3)
```
src/app/
  core/      # auth (SesionService), interceptores, guards por funcionalidad, layout/menú
  shared/    # componentes reutilizables, pipes (rut, monto, cuenta enmascarada), validadores
  features/  # auth, registro, firma, liberacion, consulta, token-virtual (una carpeta por feature)
```

## Reglas
- **Standalone components** (sin NgModules), **Signals** para el estado local y `ChangeDetectionStrategy.OnPush`.
- Control de flujo nativo (`@if`, `@for`) y `inject()` en lugar de constructores con muchos parámetros.
- Rutas por feature con `loadComponent`/`loadChildren` (lazy). Guards funcionales:
  - `sesionGuard`: sin sesión, redirige a `/login`;
  - `funcionalidadGuard('FIRMAR')`.
- **Formularios:** Reactive Forms tipados. Los validadores en `shared/validators` (`rutValidator` módulo 11, `fechaHabilValidator`, `montoMinimoValidator`) replican las reglas del backend, **que vuelve a validar**.
- **HTTP:**
  - un interceptor añade `withCredentials` y `X-Correlation-Id`;
  - otro mapea los errores RFC 7807 (`codigo`, `detail` y `errores[]` por campo) a mensajes de UI y de formulario;
  - en un 401 se redirige a `/login`.
- **Nunca** se guardan tokens ni datos de sesión en `localStorage` o `sessionStorage`. La sesión es la cookie httpOnly.
- **UI:**
  - Angular Material;
  - textos en español de Chile, tal como en los Gherkin del readme (los tests E2E los buscan literalmente);
  - montos formateados `$120.000.000`, RUT `76.543.210-3` y cuentas enmascaradas `****3344` donde corresponda.
- Accesibilidad básica: `label` en cada campo, errores asociados con `aria-describedby` y botones con texto.

## Tests
- Unitarios con Jest (`jest-preset-angular`) y Angular Testing Library: validadores, componentes de formulario y guards.
- **E2E con Playwright** (`e2e/` dentro de `frontend/`): flujos felices con los usuarios semilla del readme §1.4. Los selectores usan roles y textos visibles (`getByRole`, `getByLabel`), no clases CSS.
