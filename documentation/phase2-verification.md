# Fase 2 — Verificación del entorno (resultados reales)

Fecha: 22/23-nov-2026. Equipo de desarrollo Windows 11 · JDK 23.0.2 (compila `--release 21`) · Maven 3.9.11 (wrapper)
· Node 24.14 · Docker 29.5.2 / Compose v5.1.4. Todos los resultados proceden de ejecuciones reales; los logs
completos se generan en `documentation/verification-results/` (no versionados).

## Resultado

| Paso | Comando | Resultado |
|---|---|---|
| Prerrequisitos | `verify-env.sh prereqs` | PASS |
| Backend: unitarias + arquitectura | `./mvnw verify` (surefire) | PASS — 10 tests, 0 fallos |
| Backend: integración con PostgreSQL 17 real (Testcontainers) | `./mvnw verify` (failsafe) | PASS — 7 tests (`FlywayMigrationIT` 3, `ApplicationSmokeIT` 4) |
| Panel web | `npm ci`, `typecheck`, `test`, `build` | PASS — 5 tests; build 225 kB JS (70 kB gzip) |
| Compose: PostgreSQL + backend + panel | `verify-env.sh compose` | PASS |
| — `GET /api/v1/system/ping` | | 200, `timezone: Europe/Madrid` |
| — ruta protegida sin token (`/api/v1/workers`) | | 401 |
| — `/actuator/health` | | `UP` |
| — panel `:5173` y proxy `/api` | | 200 y respuesta del backend |
| — Flyway en PostgreSQL real | | V1 y V2 aplicadas (`success = t`); `btree_gist` 1.7 |
| — `audit_log` append-only | | `UPDATE` rechazado por trigger (prueba en transacción con `ROLLBACK`) |
| Panel en navegador | Edge headless, captura 1280×800 | Muestra "Conectado", versión, zona y hora del servidor |

## Defectos encontrados y corregidos

| # | Defecto | Corrección | Prueba que lo cubre |
|---|---|---|---|
| F1 | **El backend no arrancaba en Docker**: `SecurityConfig.apiSecurityFilterChain` pedía un `CorsConfigurationSource` y había dos (`corsConfigurationSource` y `mvcHandlerMappingIntrospector` de Spring MVC) | `@Qualifier("corsConfigurationSource")` | Nuevo `ApplicationSmokeIT` (servidor HTTP real + PostgreSQL). **Verificado que falla sin la corrección** (4 errores con el mismo mensaje) y pasa con ella. Los tests existentes no lo detectaban: `@WebMvcTest` es un corte parcial y `FlywayMigrationIT` no levanta el servidor web |
| F2 | `verify-phase1.sh` ejecutaba `docker compose down -v` al terminar **aunque los servicios ya estuvieran en marcha** (borraba la base de datos de desarrollo) y dejaba filas de prueba en `audit_log` | Renombrado a `verify-env.sh`: solo detiene lo que él levantó, con `stop` (nunca `-v`); la prueba de `audit_log` va en transacción con `ROLLBACK`; nº de migraciones esperado calculado de los ficheros | Ejecutado con los servicios en marcha: siguen arriba y `audit_log` queda con 0 filas |
| F3 | Faltaban `mvnw` y `package-lock.json` (builds no reproducibles) | Maven Wrapper 3.3.4 (Maven 3.9.11) y lockfile de `admin-web`; CI usa `./mvnw` y `npm ci` | Usados en la verificación anterior |

## Cambios de alcance aplicados

- **C1/D2 decidido:** la solución es una única aplicación web React + TypeScript + PWA. `mobile-app/` se ha movido
  con `git mv` (historial conservado) a `archive/mobile-app-expo/`, fuera de CI y del script. No se ha borrado nada.
- Documentación actualizada: README, arquitectura (cliente único PWA, Web Push en lugar de Expo Push), módulos, roadmap.

## Observaciones del entorno local (no son defectos del código)

- El puerto 5432 del equipo no está disponible (probablemente hay otro PostgreSQL); en `infrastructure/.env` se usa
  `POSTGRES_PORT=5433`. Solo afecta al acceso desde el equipo.
- El equipo se suspendió durante la primera verificación completa: el backend tardó 2533 s en arrancar y la espera
  de Compose (10 min) venció. Repetido el paso tras reanudar: PASS.
- Captura móvil con Edge headless no fiable (impone un ancho mínimo de ventana). Verificada después con Playwright (ver abajo).

## Migración a Spring Boot 4.1.2 (C6/D1, 26-nov-2026)

Se eligió 4.1.2 (22-oct-2026) en lugar de 4.1.3/4.2.0 (19-nov-2026) para no adoptar parches con menos de dos semanas.
springdoc 3.1.1, jjwt 0.13.0, ArchUnit 1.5.1, Testcontainers 2 (gestionado por Boot). Cambios: starters modulares
(`spring-boot-starter-webmvc`, `-flyway`, `-webmvc-test`, `-security-test`), nuevos paquetes de `@WebMvcTest` y
`PostgreSQLContainer`.

| Comprobación | Resultado |
|---|---|
| `./mvnw verify` | PASS — 10 unitarias + 9 de integración (`ApplicationSmokeIT` 6, `FlywayMigrationIT` 3) |
| Imagen Docker reconstruida; arranque | 14 s, sin avisos |
| ping / 401 / health / Swagger (dev) / proxy del panel | OK |
| Panel web en emulación móvil (Playwright, Pixel 7) | Correcto: sin desbordamiento, texto ajustado |

Defecto detectado en la migración y corregido: la exclusión de `UserDetailsServiceAutoConfiguration` en
`application.yml` usaba el paquete de Boot 3 y, en Boot 4, se creaba un **usuario en memoria con contraseña
generada**. Corregido al paquete `org.springframework.boot.security.autoconfigure`; `ApplicationSmokeIT` comprueba
ahora que no existe ningún `UserDetailsService`. OpenAPI pasa a estar desactivado por defecto y solo se activa en
los perfiles `dev` y `test`.

## Pendiente
- **C2/D3:** nomenclatura de paquetes del plan maestro. **C3/D4:** códigos de rol y estados en español.
- **D7:** permisos de COORDINADOR frente a ADMINISTRADOR (necesario para la Fase 3).
- CI en GitHub Actions: los cambios no se han subido; el workflow no se ha ejecutado en GitHub.
