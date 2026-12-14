# ADR-0003 · Librería común `tav-comun` y token de servicio

- **Estado:** aceptada
- **Fecha:** 2026-12-13
- **Decide:** Marco Bello (con apoyo de Claude Code)

## Contexto
El readme §2.5 exige que los microservicios solo acepten peticiones con un **JWT interno** emitido por el BFF, y §4 fija errores RFC 7807 con `codigo` y `errores[]`. Si cada uno de los 6 servicios implementa su propio filtro y su propio manejador de errores, la regla se copia 6 veces y diverge.

Además, `POST /usuarios/autenticar` se llama **antes** de que exista un usuario, así que no hay contexto de usuario que poner en el token.

## Decisión
1. Se crea el módulo Maven `services/tav-comun`, del que dependen los 6 servicios, con:
   - `seguridad`: `JwtInterno` (HS256 con `iss=tav-bff`, `aud=tav-servicios` y tolerancia de 5 s), `FiltroJwtInterno` y `ContextoUsuarioResolver`, registrados por autoconfiguración de Spring Boot. Las rutas públicas son solo `/actuator/health`, `/actuator/health/liveness` y `/actuator/health/readiness`, por coincidencia exacta.
   - `errores`: `ErrorApi`, `Problemas` y `ManejadorErroresComun` (RFC 7807 con `codigo` y `errores[]`).
2. **Token de servicio:** para `autenticar`, el BFF firma un token con `sub=bff`, sin contexto de usuario. Es **fail-closed**: el filtro solo lo acepta en las rutas que el servicio declara en `tav.seguridad.jwt-interno.rutas-token-servicio` ("MÉTODO /ruta", coincidencia exacta; en ms-usuarios, solo `POST /usuarios/autenticar`). En cualquier otra ruta responde 403 `ACCESO_DENEGADO`. Como segunda barrera, un endpoint que declara `ContextoUsuario` también lo rechaza.
   - Además, `JwtInterno` rechaza los tokens con `exp` mayor que ahora + 60 s + 5 s, para que un token firmado con un secreto filtrado no valga indefinidamente.
3. El secreto del JWT interno (`JWT_INTERNO_SECRET`) es distinto del de la sesión (`JWT_SESION_SECRET`). El BFF lo exige al arrancar, y la sesión usa `iss`/`aud` `tav-portal`, de modo que un token nunca sirve por el otro.

Librería JWT: `com.nimbusds:nimbus-jose-jwt` (Java) y `jsonwebtoken` (BFF).

## Alternativas consideradas
- **Filtro copiado en el `config` de cada servicio** (lo que decía `services/CLAUDE.md`): es simple, pero se duplica 6 veces y las correcciones de seguridad hay que aplicarlas en todos los servicios.
- **Spring Security con resource server OAuth2:** es estándar, pero agrega una cadena de filtros, CSRF y configuración que no aporta en una red interna con un solo emisor. Se descarta por costo y plazo.
- **`autenticar` sin token (ruta pública):** deja expuesto un endpoint de verificación de credenciales a cualquiera dentro de la red Docker. Se descarta.

## Consecuencias
- La regla de autenticación interna y el formato de errores son uniformes desde el primer servicio. Un servicio nuevo solo agrega la dependencia.
- La spec de HU-01 la llamaba `tav-seguridad-interna`. Se renombró a `tav-comun` porque también contiene el manejo de errores.
- Se actualizan el readme §2.3 y §2.5 y `services/CLAUDE.md`.

## Actualización (2026-12-13, HU-03): claim `empresaRut`
- El JWT de usuario agrega el claim opcional **`empresaRut`**: el RUT de la empresa activa, sin puntos y con guion (`76123456-0`). El BFF lo toma de la sesión (`empresaActiva.rut`).
- `ContextoUsuario` pasa a ser `{usuarioId, rut, empresaId, empresaRut, tipo, funcionalidades}` y agrega `tieneEmpresaActiva()` (id **y** RUT presentes).
- **Motivo:** ms-operaciones necesita el RUT de la empresa para validar RN-02 (la cuenta de cargo pertenece a la empresa, consultando al core por `rutTitular`) y para guardar `rut_empresa`. Se descartó que ms-operaciones consulte a ms-usuarios en cada registro: agrega una llamada síncrona y un acoplamiento nuevo por un dato que el BFF ya tiene en la sesión firmada.
- El claim viaja firmado por el BFF, igual que `empresaId`; el servicio no confía en ningún RUT de empresa que llegue en el body.
