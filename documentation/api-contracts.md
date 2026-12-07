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

## Fase 3 — implementado (autenticación y usuarios)

| Método | Ruta | Acceso | Notas |
|---|---|---|---|
| POST | `/api/v1/auth/login` | Público | `{email, password}` → `200 {accessToken, tokenType, expiresAt, user}` + cookie `pv_refresh`. `401 credenciales-invalidas` (mismo mensaje si el correo no existe, la contraseña falla o la cuenta está bloqueada/desactivada) |
| POST | `/api/v1/auth/refresh` | Cookie | Rota el refresh token. `401 sesion-invalida` y borra la cookie si no es válido |
| POST | `/api/v1/auth/logout` | Cookie | `204`; revoca el refresh token y borra la cookie. Idempotente |
| GET | `/api/v1/auth/me` | Autenticado | Usuario con `role`, `permissions`, `locked`, `lastLoginAt` |
| POST | `/api/v1/auth/password` | Autenticado | `{currentPassword, newPassword}` → `204`; cierra todas las sesiones. `422 contrasena-actual-incorrecta`, `400 contrasena-debil` |
| GET | `/api/v1/users` | `USUARIOS_GESTIONAR` | Lista ordenada por nombre |
| POST | `/api/v1/users` | `USUARIOS_GESTIONAR` | `{email, fullName, role, password}` → `201` + `Location`. `409 email-duplicado`, `400 contrasena-debil` |
| PATCH | `/api/v1/users/{id}` | `USUARIOS_GESTIONAR` | `{fullName?, role?, status?, newPassword?}`. `422 auto-modificacion` (propio rol/estado), `422 ultimo-administrador` |

Roles: `ADMINISTRADOR` (todos los permisos), `COORDINADOR` (`CLIENTES_GESTIONAR`, `TRABAJADORES_GESTIONAR`,
`SERVICIOS_GESTIONAR`, `CALENDARIO_VER_TODO`), `TRABAJADOR` (`AGENDA_PROPIA`). Sin permiso: `403 sin-permiso`.
Los errores llevan `type = urn:pv:problem:<código>`; los de validación, `errors[{field, message}]`.

## Fase 4 — implementado (clientes y trabajadores)

Listados paginados: `?q=&status=ACTIVO|INACTIVO&page=0&size=20` → `{content, page, size, totalElements, totalPages}`
(`size` máx. 100). `q` busca sin distinguir mayúsculas ni acentos. Las modificaciones (`PUT`) exigen `version`
(la leída); si otro usuario cambió el registro → `409 modificacion-concurrente`. Nada se borra: `PATCH …/status`.

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| GET / POST | `/api/v1/clients` | `CLIENTES_GESTIONAR` | `q` busca en nombre, NIF, correo, teléfono y nombre de la persona atendida. `400 nif-invalido`, `409 nif-duplicado` |
| GET / PUT | `/api/v1/clients/{id}` | `CLIENTES_GESTIONAR` | Ficha con `recipients[]` |
| PATCH | `/api/v1/clients/{id}/status` | `CLIENTES_GESTIONAR` | `{status}` |
| POST | `/api/v1/clients/{id}/recipients` | `CLIENTES_GESTIONAR` | Persona atendida: `{fullName, birthDate, phone, address, postalCode, city, careNotes}` |
| PUT / PATCH | `/api/v1/clients/{id}/recipients/{rid}` · `…/status` | `CLIENTES_GESTIONAR` | `careNotes` es dato de salud: en auditoría solo "modificado" |
| GET / POST | `/api/v1/workers` | `TRABAJADORES_GESTIONAR` | DNI/NIE obligatorio (no CIF). Resumen con `hasAccess`, `expiredQualifications`, `pendingAbsences` |
| GET / PUT | `/api/v1/workers/{id}` | `TRABAJADORES_GESTIONAR` | Ficha con `qualifications[]`, `availability[]`, `absences[]` |
| PATCH | `/api/v1/workers/{id}/status` | `TRABAJADORES_GESTIONAR` | La baja desactiva también su usuario |
| POST | `/api/v1/workers/{id}/access` | `TRABAJADORES_GESTIONAR` + `USUARIOS_GESTIONAR` | `{password}` → crea usuario TRABAJADOR con su correo. `422 email-obligatorio`, `409 acceso-ya-existe` |
| POST / DELETE | `/api/v1/workers/{id}/qualifications[/{qid}]` | `TRABAJADORES_GESTIONAR` | `{type, description, issuedOn, expiresOn}` |
| PUT | `/api/v1/workers/{id}/availability` | `TRABAJADORES_GESTIONAR` | Semana completa `[{dayOfWeek 1-7, start "HH:mm", end}]`. `400 disponibilidad-invalida` si se solapan |
| POST | `/api/v1/workers/{id}/absences` | `TRABAJADORES_GESTIONAR` | Registro por la oficina (queda APROBADA; puede ser retroactiva). `409 ausencia-solapada` |
| GET | `/api/v1/absences/pending` | `TRABAJADORES_GESTIONAR` | Solicitudes pendientes |
| POST | `/api/v1/absences/{id}/approve` · `reject` · `cancel` | `TRABAJADORES_GESTIONAR` | `422 transicion-no-permitida` |
| GET | `/api/v1/workers/me` | `AGENDA_PROPIA` | Ficha propia (sin notas internas). `404 perfil-no-vinculado` |
| POST | `/api/v1/workers/me/absences` · `…/{id}/cancel` | `AGENDA_PROPIA` | Solicitud (SOLICITADA, no en el pasado) / retirada. Una ausencia ajena → 404 |

## Fase 5 — implementado (servicios y asignaciones)

Horario: `date` + `startTime`/`endTime` en **Europe/Madrid**; si `endTime <= startTime` el servicio termina al día
siguiente (noches). Máx. 24 h. La respuesta incluye además `start`/`end` (instantes UTC), `overnight` y
`durationMinutes` reales (los cambios de hora cuentan). Estados: `PENDIENTE` → `OFERTADO` → `ASIGNADO`; `CANCELADO`
(nunca se borra).

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| GET / POST | `/api/v1/services` | `SERVICIOS_GESTIONAR` | `?from=&to=` (días), `status`, `workerId`, `clientId`, `q`. Alta: `{careRecipientId, serviceTypeId, date, startTime, endTime, instructions}`. `400 servicio-en-pasado`, `422 persona-no-programable` |
| GET / PUT | `/api/v1/services/{id}` | `SERVICIOS_GESTIONAR` | Ficha con `recipient` (incl. notas de cuidado) y `assignments[]`. `PUT` con `version` |
| POST | `/api/v1/services/{id}/assign` | `SERVICIOS_GESTIONAR` | `{workerId}` — asignación directa; retira propuestas abiertas |
| POST | `/api/v1/services/{id}/offer` | `SERVICIOS_GESTIONAR` | `{workerIds[]}` (1–20, con acceso a la app). `422 trabajador-sin-acceso` |
| POST | `/api/v1/services/{id}/unassign` · `cancel` | `SERVICIOS_GESTIONAR` | `{reason}` (obligatorio al cancelar). `422 estado-no-permite` |
| GET | `/api/v1/services/{id}/history` | `SERVICIOS_GESTIONAR` | Historial desde `audit_log` |
| GET / POST / PATCH | `/api/v1/service-types[/{id}]` | `SERVICIOS_GESTIONAR` | Catálogo; desactivar no afecta a servicios existentes |
| GET | `/api/v1/care-recipients?q=` | `SERVICIOS_GESTIONAR` o `CLIENTES_GESTIONAR` | Buscador para programar (sin notas de salud) |
| GET | `/api/v1/workers/me/services?from=&to=` | `AGENDA_PROPIA` | Mis servicios asignados (30 días por defecto, máx. 62); incluye notas de cuidado |
| GET | `/api/v1/workers/me/offers` | `AGENDA_PROPIA` | Propuestas abiertas (sin notas de salud) |
| POST | `/api/v1/workers/me/offers/{assignmentId}/accept` · `reject` | `AGENDA_PROPIA` | Gana la primera aceptación (bloqueo de fila + índice único): `409 oferta-no-disponible` al resto. Ajena → 404 |

## Fase 6 — implementado (conflictos de agenda y calendario)

Asignar, proponer, aceptar y reprogramar un servicio asignado comprueban si el trabajador puede hacerlo:
otro servicio solapado o sin margen de desplazamiento (`app.scheduling.travel-buffer`, 30 min por defecto; 0 en la
misma dirección), o una ausencia solicitada/aprobada que toca algún día del servicio (Europe/Madrid). Si no puede:
`409 conflicto-agenda` con `trabajador` y `conflictos[]` (textos). Estar fuera de la disponibilidad habitual es solo un aviso.

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| GET | `/api/v1/services/{id}/candidates?q=` | `SERVICIOS_GESTIONAR` | Trabajadores de alta con `conflicts[{kind, blocking, message}]`; primero los libres |
| GET | `/api/v1/services/conflicts?from=&to=` | `SERVICIOS_GESTIONAR` | Servicios asignados que su trabajador ya no puede hacer (p. ej. baja posterior) |

## Fase 7 — implementado (horas reales y kilómetros)

Sin proveedor de mapas (`app.routing.provider=none`, por defecto): la agenda usa el margen fijo y los km de
desplazamiento quedan `PENDIENTE` para entrada manual. Con proveedor, el margen pasa a ser la ruta real +
`app.scheduling.travel-slack` (10 min); si el proveedor falla, se vuelve al margen fijo sin error para el usuario.

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| POST | `/api/v1/workers/me/services/{id}/check-in` | `AGENDA_PROPIA` | Desde 1 h antes del inicio hasta el fin programado; `422 fichaje-demasiado-pronto` / `fichaje-fuera-de-plazo` / `entrada-ya-fichada`. Servicio ajeno → 404 |
| POST | `/api/v1/workers/me/services/{id}/check-out` | `AGENDA_PROPIA` | `{note?, serviceKm?}`; el servicio queda `REALIZADO` y se dan de alta sus km. Sin entrada → `422 sin-entrada` |
| PUT | `/api/v1/services/{id}/execution` | `SERVICIOS_GESTIONAR` | `{date, startTime, endTime, reason, note?, serviceKm?}`: registra o corrige las horas reales (auditado). `422 horas-en-futuro` / `horas-lejos-del-horario` |
| GET | `/api/v1/mileage?from=&to=&serviceId=&workerId=&status=` | `SERVICIOS_GESTIONAR` | `status`: `PENDIENTE` (por revisar), `CALCULADO`, `AUTORIZADO` |
| PUT | `/api/v1/mileage/{id}/authorized` | `KILOMETROS_AUTORIZAR` | `{km, reason, version}`: km que cuentan (corrección o entrada manual); `409` si la versión no coincide |
| PUT | `/api/v1/mileage/{id}/billable` | `KILOMETROS_AUTORIZAR` | `{billable, version}`: si se cobran al cliente |
| POST | `/api/v1/mileage/{id}/recalculate` | `SERVICIOS_GESTIONAR` | Vuelve a pedir la ruta; `409 km-ya-calculados` si ya hay cálculo |

`GET /services/{id}` incluye `execution {actualStart, actualEnd, actualMinutes, differenceMinutes, startSource,
endSource, note}`. Con horas reales registradas (aunque solo sea la entrada), reprogramar el horario, desasignar o
cancelar responden `422 servicio-iniciado`. La agenda del trabajador incluye `status`, `actualStart` y `actualEnd`.

## Fase 8 — implementado (tarifas y liquidaciones)

Cliente y trabajador **por separado**. Cliente: horas programadas; trabajador: horas reales redondeadas al cuarto de
hora; suplementos % nocturno (22–06 h) y % domingo/festivo; km que cuentan × €/km. Se aplica la tarifa vigente más
específica (persona y tipo > persona > tipo > general).

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| GET | `/api/v1/rates?party=CLIENTE\|TRABAJADOR` | `TARIFAS_GESTIONAR` | |
| POST | `/api/v1/rates` | `TARIFAS_GESTIONAR` | `{party, partyId?, serviceTypeId?, hourlyAmount, perKmAmount, nightPct?, holidayPct?, validFrom, validTo?}`; `409 tarifa-solapada` |
| PUT | `/api/v1/rates/{id}` | `TARIFAS_GESTIONAR` | Importes y vigencia + `version` (el ámbito no cambia) |
| GET/POST/DELETE | `/api/v1/holidays?year=` · `/api/v1/holidays` · `/api/v1/holidays/{día}` | `TARIFAS_GESTIONAR` | `409 festivo-duplicado` |
| GET | `/api/v1/settlements?party=&status=&from=&to=` | `LIQUIDACIONES_GESTIONAR` | |
| POST | `/api/v1/settlements` | `LIQUIDACIONES_GESTIONAR` | `{party, partyId, from, to}` → BORRADOR; `422 sin-servicios`; `409 servicio-ya-liquidado` (concurrencia) |
| GET | `/api/v1/settlements/{id}` | `LIQUIDACIONES_GESTIONAR` | Líneas con instantánea de tarifa e `issues[]` |
| POST | `/api/v1/settlements/{id}/recalculate` · `/adjustments` | `LIQUIDACIONES_GESTIONAR` | Solo en BORRADOR; ajuste `{amount ≠ 0, reason}` |
| POST | `/api/v1/settlements/{id}/approve` · `/pay` · `/cancel` | `LIQUIDACIONES_GESTIONAR` | `{version, reason?}`; aprobar con incidencias → `422 liquidacion-estado` |
| GET | `/api/v1/settlements/{id}/export.csv` | `LIQUIDACIONES_GESTIONAR` | CSV para Excel (`;`, coma decimal, UTF-8 con BOM) |

## Servicios disponibles y avisos — implementado

Asignación exclusiva: la oficina publica el servicio a **todos los trabajadores disponibles** (activos, con acceso y
sin conflicto de agenda bloqueante); el **primero que acepta** se lo queda y a los demás se les avisa.

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| POST | `/api/v1/services/{id}/publish` | `SERVICIOS_GESTIONAR` | Crea las propuestas que falten y avisa. Estado OFERTADO (en pantalla «Disponible»). `422 sin-trabajadores-disponibles`; `409 oferta-no-disponible` si ya está asignado o ha empezado |
| POST | `/api/v1/workers/me/offers/{id}/accept` | `AGENDA_PROPIA` | (Fase 5) Solo uno gana: el resto recibe `409 oferta-no-disponible` «El servicio ya fue asignado a otra persona o ya no está disponible.» |
| GET | `/api/v1/notifications/me?limit=` | sesión | Avisos propios, los más recientes primero |
| GET | `/api/v1/notifications/me/unread-count` | sesión | `{unread}` (la campana lo consulta cada 30 s) |
| POST | `/api/v1/notifications/me/{id}/read` · `/read-all` | sesión | `204`; aviso ajeno → `404` |

Avisos que se generan: **Servicio disponible** (a cada trabajador propuesto), **Servicio confirmado** (a quien acepta),
**«{nombre} ha aceptado un servicio»** (a la oficina: usuarios con `SERVICIOS_GESTIONAR`), **Servicio ya no
disponible** (a los demás propuestos), **Te han asignado un servicio**, **Ya no tienes este servicio** y **Servicio
cancelado**. El texto describe tipo, persona atendida, día y horas, nunca datos de salud. Sin duplicados
(`dedupe_key` única por destinatario).

### Fase 9 — correo y push

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| GET | `/api/v1/notifications/me/preferences` | sesión | `{emailEnabled, pushEnabled, email, accountEmail, emailAvailable, pushAvailable, devices}` |
| PUT | `/api/v1/notifications/me/preferences` | sesión | `{emailEnabled, pushEnabled, email?}`; `email` vacío = el de la cuenta; no válido → `400 email-invalido` |
| GET | `/api/v1/notifications/push/public-key` | sesión | `{publicKey}` (VAPID, Base64 URL) o `null` si el push no está configurado |
| POST | `/api/v1/notifications/me/push-subscriptions` | sesión | `{endpoint, keys:{p256dh, auth}}` → `204`. Solo servicios push conocidos (si no, `400 push-suscripcion-invalida`); sin claves en el servidor → `422 push-no-disponible` |
| DELETE | `/api/v1/notifications/me/push-subscriptions` | sesión | `{endpoint}` → `204` |

Cada aviso nuevo apunta en la misma transacción sus envíos (`CORREO` si la persona lo tiene activado y el servidor
tiene correo; `PUSH` si tiene algún dispositivo). «Servicio ya no disponible» no va por correo. Nuevo tipo
`SERVICIO_RECORDATORIO` (el día anterior desde las 18:00).

## Facturación por tiempo trabajado y km — implementado

`TOTAL = HORAS TRABAJADAS × PRECIO HORA DEL DÍA + KM × PRECIO KM`, por separado para el cliente y el trabajador.
Horas reales (entrada/salida) redondeadas al cuarto de hora; sábados, domingos y festivos al precio de fin de
semana (`weekendHourlyAmount`); un servicio que cruza la medianoche cobra cada tramo a su precio.

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| POST/PUT | `/api/v1/rates` | `TARIFAS_GESTIONAR` | Nuevo campo opcional `weekendHourlyAmount` |
| GET | `/api/v1/billing/services/{id}` | `LIQUIDACIONES_GESTIONAR` | `{completed, client:{settled, settlementId, settlementStatus, line}, worker:{…}, margin}`; `line` con `minutes`, `weekendMinutes`, `hourlyAmount`, `weekendHourlyAmount`, `perKmAmount`, `km`, `timeAmount`, `kmAmount`, `total`, `issues` |
| POST | `/api/v1/settlements/{id}/payments` (alias `/pay`) | `LIQUIDACIONES_GESTIONAR` | `{version, amount?, paidOn?, method, reference?}`; parcial o total (sin importe = todo lo pendiente); supera lo pendiente → `400 importe-supera-pendiente`; fecha futura → `400`; al cubrir el total → PAGADA |
| GET | `/api/v1/settlements/receivables?party=CLIENTE\|TRABAJADOR` | `LIQUIDACIONES_GESTIONAR` | Cuentas por cobrar (o pagos pendientes a trabajadores) |
| GET | `/api/v1/reports/finance?from=&to=` | `LIQUIDACIONES_GESTIONAR` | Máximo 1 año. `totals` (ingresos tiempo/km, coste, rentabilidad, km, cobrado, pendiente), `months`, `workers`, `services` (500 máx.) |

El detalle de una liquidación incluye `paidTotal`, `outstanding` y `payments[]`; cada línea, `weekendMinutes`,
`weekendHourlyAmount` y `timeAmount`. Una liquidación con pagos no se puede anular.

## Fase 10 — implementado (panel e informes)

| Método | Ruta | Permiso | Notas |
|---|---|---|---|
| GET | `/api/v1/dashboard` | `SERVICIOS_GESTIONAR` | `{date, today, upcoming, reviews, month, money?, load[14]}`; `money` solo con `LIQUIDACIONES_GESTIONAR` |
| GET | `/api/v1/reports/activity?from=&to=` | `SERVICIOS_GESTIONAR` | Máx. 1 año. `{totals, days, types, workers, clients, cancelReasons}` |
| GET | `/api/v1/reports/activity.csv?from=&to=` | `SERVICIOS_GESTIONAR` | CSV para Excel |
| GET | `/api/v1/reports/finance.csv?from=&to=` | `LIQUIDACIONES_GESTIONAR` | CSV del informe económico |

## Fases siguientes — alcance previsto (numeración anterior; ver roadmap.md)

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
