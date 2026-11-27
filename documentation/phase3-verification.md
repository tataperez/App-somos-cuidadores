# Fase 3 — Autenticación y roles (resultados reales)

Fecha: 26/27-nov-2026. Rama `fase-3-autenticacion`. Entorno: Windows 11, JDK 23 (`--release 21`), Spring Boot 4.1.2,
Node 24, Docker Compose (PostgreSQL 17), Microsoft Edge instalado (Playwright 1.65, canal msedge).

## Qué se ha construido

**Backend (`identity`, `audit`, `shared`)**
- Migración `V3__identity.sql`: `app_user` (rol único, estado, intentos fallidos, bloqueo, bloqueo optimista) y
  `refresh_token` (hash SHA-256, familia de rotación, motivo de revocación) con restricciones `CHECK`.
- Roles en español (D4) con matriz de permisos (D7): ADMINISTRADOR = todo; COORDINADOR = clientes, trabajadores,
  servicios y calendario; TRABAJADOR = agenda propia.
- Login, renovación con rotación y detección de reutilización, logout, `/me`, cambio de contraseña, gestión de
  usuarios (alta, rol, estado, restablecer contraseña), primer administrador desde variables de entorno.
- Seguridad: JWT HS256 de 15 min (Spring Security Resource Server, sin código criptográfico propio), cookie
  `HttpOnly; SameSite=Strict; Path=/api/v1/auth`, BCrypt 12, bloqueo de 15 min tras 5 fallos, respuestas idénticas
  para correo inexistente/contraseña errónea (con tiempo de hash simulado), `@PreAuthorize` por permiso,
  401/403 en Problem Details. `JWT_SECRET` < 32 bytes o con valor de ejemplo impide arrancar.
- Auditoría en la misma transacción: `LOGIN_OK`, `LOGIN_FALLIDO`, `LOGIN_RECHAZADO`, `LOGOUT`, `SESION_REUTILIZADA`,
  `CONTRASENA_CAMBIADA`, `USUARIO_CREADO`, `USUARIO_MODIFICADO` (con diferencias antes/después; nunca contraseñas).
- Errores de dominio comunes (`shared.domain.exception`) → `GlobalExceptionHandler` (`urn:pv:problem:<código>`).
- Nomenclatura de paquetes del plan (D3) y nueva regla ArchUnit: entre módulos solo `port.input` o `domain`.

**Frontend (`admin-web`)** — React Router 8.5.1, React Hook Form 7.92 + Zod 4.6
- Login, sesión recuperada al recargar (cookie), access token solo en memoria, renovación única ante 401
  (compartida entre peticiones y entre pestañas con Web Locks), aviso de sesión caducada.
- Zonas por rol: `/panel` (administración y coordinación) y `/trabajador`; "Usuarios" solo con `USUARIOS_GESTIONAR`;
  "Mi cuenta" con cambio de contraseña. Interfaz adaptada a móvil (objetivos táctiles de 44 px, etiquetas reales).

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | Dominio (roles, correo, política de contraseñas incl. límite de 72 bytes de BCrypt, bloqueo, tokens), `AuthService` (11), `UserAdministrationService` (9), ArchUnit (5 reglas) | **44/44 PASS** |
| Backend integración (Testcontainers, HTTP real + PostgreSQL 17) | `AuthFlowIT` (8 escenarios: cookie y cabeceras, permisos por rol, token manipulado → 401, rotación y logout, bloqueo + auditoría + ausencia de contraseñas en `audit_log`, validación/duplicado/contraseña débil, desactivación corta la sesión, auto-degradación → 422, cambio de contraseña), `ApplicationSmokeIT` (6), `FlywayMigrationIT` (3) | **17/17 PASS** |
| Frontend unitarias (Vitest) | Cliente HTTP (renovación única, concurrencia, sesión caducada, Problem Details, sin red), rutas por rol, login, logout, sesión caducada, alta de usuario, duplicado, no auto-modificación | **24/24 PASS**; typecheck y build OK |
| E2E (Playwright + Edge, entorno Docker real) | Escritorio y móvil (Pixel 7): credenciales erróneas; administración crea trabajador; el trabajador entra a su agenda, no accede al panel, la sesión sobrevive a recargar, la cookie es HttpOnly/Strict y no hay JWT en `localStorage`; logout | **4/4 PASS** (capturas revisadas) |
| Compose smoke | ping, 401, health, proxy, **3 migraciones**, `audit_log` append-only | PASS |
| Manual con curl/Python en Docker | login del administrador inicial, `/me`, `/users`, refresh con cookie | OK |

## Defectos encontrados durante la fase y corregidos

| # | Defecto | Corrección |
|---|---|---|
| F1 | BCrypt solo admite 72 bytes y Spring Security lanza excepción si se supera (error 500 en login con contraseña larga) | Política: 12–64 caracteres y ≤ 72 bytes; el hasher rechaza en silencio (mismo tiempo) entradas mayores. Test específico |
| F2 | `update` de usuario modificaba el objeto antes de comprobar la regla del último administrador | Validación antes de cualquier cambio. Test |
| F3 | `char(64)` en `refresh_token.token_hash` habría fallado la validación de esquema de Hibernate | `varchar(64)` antes de aplicar la migración |
| F4 | Tests de interfaz sin limpieza del DOM entre casos (falsos fallos) | `cleanup()` en `src/test/setup.ts` |
| F5 | CI `compose-smoke` exigía exactamente 2 migraciones | Cuenta los ficheros `V*__*.sql` |
| F6 (entorno local) | La contraseña inicial generada en Windows con `openssl rand -base64` contenía un `\r` invisible | Regenerada (alfanumérica); el administrador de desarrollo se recreó |

## Decisiones aplicadas con la opción recomendada (revisables)

- D1 Spring Boot 4.1.2 · D3 nomenclatura del plan · D4 roles/estados en español · D7 permisos de COORDINADOR.
- Rol único por usuario (en lugar de tablas `role`/`permission`): más simple; ampliable si se necesitan roles configurables.
- Recuperación de contraseña: por ahora la restablece un administrador. El autoservicio por correo requiere SMTP (D8/Fase 9).

## Limitaciones conocidas

- Un access token ya emitido sigue siendo válido hasta 15 min tras desactivar al usuario o cambiar su rol
  (el refresh se corta al instante). Aceptable para esta fase; si se necesita corte inmediato, se puede validar
  la versión del usuario en cada petición.
- No hay límite de intentos por IP (solo por cuenta). Recomendado añadirlo en el proxy de producción (Fase 13).
- Las E2E crean usuarios `e2e-*@pv.test` en la base de datos de desarrollo y no están en la CI (requieren el stack).
- La CI de GitHub no se ha ejecutado: el repositorio no tiene remoto.
