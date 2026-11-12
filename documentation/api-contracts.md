# Contratos API iniciales (v1)

La API se documenta con **OpenAPI** generado por springdoc a partir del código
(`/v3/api-docs`, `/swagger-ui.html`; deshabilitado en el perfil `prod`). Este documento fija las convenciones y el
alcance de endpoints por fase; los esquemas definitivos de cada recurso se publican en OpenAPI al implementarlos.

## Convenciones

- Base: `/api/v1`. JSON UTF-8. Autenticación: `Authorization: Bearer <JWT>` (salvo endpoints públicos).
- Identificadores: UUID. Fechas/horas: ISO-8601 **con offset** (`2026-07-01T12:00:00+02:00`).
- Importes: objeto `{ "amount": "37.50", "currency": "EUR" }` (cadena decimal, nunca `float`).
- Paginación: `?page=0&size=20&sort=campo,asc` → `{ content[], page, size, totalElements, totalPages }`.
- Errores: `application/problem+json` (RFC 9457): `type`, `title`, `status`, `detail`, `instance` y, para validación, `errors[]` con `field` y `message`.
- Códigos: `400` validación · `401` sin autenticar · `403` sin permiso · `404` no existe **o** sin alcance · `409` conflicto de negocio · `422` regla de negocio incumplida.
- Concurrencia optimista: `ETag`/`If-Match` con la versión de la entidad en `PUT/PATCH`.
- Versionado: cambios incompatibles ⇒ `/api/v2`.

## Fase 1 — implementado

| Método | Ruta | Acceso | Respuesta |
|---|---|---|---|
| GET | `/api/v1/system/ping` | Público | `200 { application, version, timezone, serverTime }` |
| GET | `/actuator/health` | Público | `200 { status }` (sin detalles) |
| GET | `/v3/api-docs`, `/swagger-ui.html` | Público (solo dev) | OpenAPI |

Cualquier otra ruta responde `401` sin credenciales.

## Fases siguientes — alcance previsto

**Fase 2 · identity** — `ADMIN` salvo indicación

| Método | Ruta | Notas |
|---|---|---|
| POST | `/auth/login` | Público. `{email, password}` → `{accessToken, refreshToken, expiresIn}`; límite de intentos |
| POST | `/auth/refresh` | Público. Rotación de refresh token |
| POST | `/auth/logout` | Autenticado. Revoca el refresh token |
| GET | `/auth/me` | Autenticado. Usuario, roles y permisos |
| GET/POST | `/users` | Listar / crear usuario |
| GET/PATCH | `/users/{id}` | Detalle / editar (rol, estado) |
| POST | `/users/{id}/password-reset` | Iniciar restablecimiento |

**Fase 3 · clients, workers**

| Método | Ruta | Notas |
|---|---|---|
| GET/POST | `/clients`, `/clients/{id}` (PATCH) | Admin |
| GET/POST | `/clients/{id}/care-recipients`; `/care-recipients/{id}` | Admin; `WORKER` solo de sus servicios, sin notas de salud completas salvo necesidad |
| GET/POST | `/workers`, `/workers/{id}` (PATCH) | Admin; `WORKER` solo `/workers/me` |
| GET/POST | `/workers/{id}/absences` | Admin; trabajador solicita las suyas |
| GET/POST | `/service-types` | Catálogo |

**Fase 4 · scheduling**

| Método | Ruta | Notas |
|---|---|---|
| GET/POST | `/services`, `/services/{id}` (PATCH) | Admin |
| POST | `/services/{id}/assign` | Asignación directa `{workerId}`. `409` si ya asignado; `422` con `type` `…/worker-overlap`, `…/worker-absence`, `…/travel-time` |
| POST | `/services/{id}/publish` | Publica oferta `{expiresAt, targetWorkerIds?}` |
| GET | `/offers` | `WORKER`: ofertas visibles y **compatibles** con su agenda |
| POST | `/offers/{id}/accept` | `WORKER`. Atómico: gana la primera aceptación (`409` al resto); `422` si se solapa |
| POST | `/assignments/{id}/confirm` · `/cancel` | Confirmación (dispara recordatorio) / cancelación |
| GET | `/workers/me/schedule?from=&to=` | Agenda del trabajador |

**Fase 5 · ejecución y kilómetros**

| Método | Ruta | Notas |
|---|---|---|
| POST | `/assignments/{id}/execution/start` · `/end` | Horas reales (`WORKER`) |
| PATCH | `/assignments/{id}/execution` | Corrección por admin (auditada) |
| GET | `/assignments/{id}/mileage` | Km calculados y autorizados |
| PUT | `/assignments/{id}/mileage/authorized` | `{kmAuthorized, reason}` — Admin |

**Fase 6 · billing** — `GET/PUT /rates/client`, `/rates/worker`; `GET /services/{id}/charge`;
`GET /assignments/{id}/payment`; `GET /billing/summary?from=&to=`.

**Fase 7 · notifications** — `POST /devices` (registrar token push), `DELETE /devices/{id}`,
`GET /notifications/me`.

**Fase 8 · audit** — `GET /audit-logs?entityType=&entityId=&actor=&from=&to=` (Admin con permiso específico).
