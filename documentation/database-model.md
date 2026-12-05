# Modelo de datos (PostgreSQL)

> **Estado:** diseño objetivo. En la Fase 1 solo existen las migraciones `V1` (extensión `btree_gist`) y
> `V2` (`audit_log`). El resto de tablas se crea con Flyway en la fase de su módulo.

## Convenciones

- Claves primarias `uuid` (generadas en la aplicación; UUIDv7 recomendado por localidad de índice).
- Fechas/horas: `timestamptz`. Importes: `numeric(12,2)` en EUR. Kilómetros: `numeric(8,2)`. Duraciones: minutos `integer`.
- Todas las tablas de negocio: `created_at`, `updated_at`, `created_by`, `updated_by`, `version` (bloqueo optimista).
- Borrado lógico (`deleted_at`) para entidades con datos personales o económicos; el borrado físico solo por proceso RGPD.
- Nombres en inglés y `snake_case`; textos de interfaz en español.
- El esquema lo modifica **solo Flyway** (`ddl-auto=validate`); migraciones inmutables una vez aplicadas.

## Diagrama entidad-relación

```mermaid
erDiagram
    APP_USER ||--o{ USER_ROLE : tiene
    ROLE ||--o{ USER_ROLE : asigna
    ROLE ||--o{ ROLE_PERMISSION : concede
    PERMISSION ||--o{ ROLE_PERMISSION : incluida
    APP_USER ||--o| WORKER : "perfil de"
    APP_USER ||--o{ REFRESH_TOKEN : emite
    APP_USER ||--o{ DEVICE_TOKEN : registra

    WORKER ||--o{ WORKER_ABSENCE : "tiene ausencias"
    CLIENT ||--o{ CARE_RECIPIENT : contrata
    CARE_RECIPIENT ||--o{ SERVICE_LOCATION : "se atiende en"

    CARE_RECIPIENT ||--o{ SERVICE : recibe
    SERVICE_TYPE ||--o{ SERVICE : clasifica
    SERVICE_LOCATION ||--o{ SERVICE : ubica
    SERVICE ||--o| SERVICE_OFFER : "puede publicarse como"
    SERVICE ||--o{ SERVICE_ASSIGNMENT : "se asigna mediante"
    WORKER ||--o{ SERVICE_ASSIGNMENT : realiza
    SERVICE_ASSIGNMENT ||--o| SERVICE_EXECUTION : "horas reales"
    SERVICE_ASSIGNMENT ||--o| MILEAGE_RECORD : desplazamiento

    SERVICE_TYPE ||--o{ CLIENT_RATE : "tarifa cliente"
    SERVICE_TYPE ||--o{ WORKER_RATE : "tarifa trabajador"
    SERVICE ||--o| CLIENT_CHARGE : "importe cliente"
    SERVICE_ASSIGNMENT ||--o| WORKER_PAYMENT : "importe trabajador"
    SERVICE_ASSIGNMENT ||--o{ NOTIFICATION : "recordatorios"

    APP_USER {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar role "ADMINISTRADOR|COORDINADOR|TRABAJADOR"
        varchar status "ACTIVO|DESACTIVADO"
        int failed_login_attempts
        timestamptz locked_until
        timestamptz last_login_at
    }
    ROLE {
        uuid id PK
        varchar code UK "(no implementada: rol único en app_user)"
    }
    PERMISSION {
        uuid id PK
        varchar code UK
    }
    WORKER {
        uuid id PK
        uuid user_id FK
        varchar tax_id UK
        varchar full_name
        varchar phone
        varchar status
        numeric home_lat
        numeric home_lng
    }
    WORKER_ABSENCE {
        uuid id PK
        uuid worker_id FK
        tstzrange period
        varchar type "VACATION|SICK|PERSONAL|OTHER"
        varchar status
    }
    CLIENT {
        uuid id PK
        varchar full_name
        varchar tax_id
        varchar email
        varchar phone
        varchar billing_address
    }
    CARE_RECIPIENT {
        uuid id PK
        uuid client_id FK
        varchar full_name
        date birth_date
        text care_notes "dato de salud: acceso restringido"
    }
    SERVICE_LOCATION {
        uuid id PK
        uuid care_recipient_id FK
        varchar address
        numeric lat
        numeric lng
    }
    SERVICE_TYPE {
        uuid id PK
        varchar code UK
        varchar name
        boolean active
    }
    SERVICE {
        uuid id PK
        uuid care_recipient_id FK
        uuid service_type_id FK
        uuid location_id FK
        timestamptz scheduled_start
        timestamptz scheduled_end
        varchar assignment_mode "DIRECT|OFFER"
        varchar status "DRAFT|PUBLISHED|ASSIGNED|CONFIRMED|IN_PROGRESS|COMPLETED|CANCELLED"
    }
    SERVICE_OFFER {
        uuid id PK
        uuid service_id FK
        timestamptz published_at
        timestamptz expires_at
        varchar status "OPEN|ACCEPTED|EXPIRED|WITHDRAWN"
    }
    SERVICE_ASSIGNMENT {
        uuid id PK
        uuid service_id FK
        uuid worker_id FK
        varchar source "ADMIN_DIRECT|OFFER_ACCEPTED"
        varchar status "ASSIGNED|CONFIRMED|IN_PROGRESS|COMPLETED|CANCELLED"
        tstzrange service_range
        tstzrange blocked_range "servicio + viaje antes/después"
        timestamptz confirmed_at
    }
    SERVICE_EXECUTION {
        uuid id PK
        uuid assignment_id FK
        timestamptz actual_start
        timestamptz actual_end
        integer scheduled_minutes
        integer actual_minutes
        varchar status "PENDING|SUBMITTED|APPROVED"
    }
    MILEAGE_RECORD {
        uuid id PK
        uuid assignment_id FK
        numeric km_calculated "por mapas, inmutable"
        varchar routing_provider
        numeric km_authorized "corrección autorizada"
        uuid authorized_by FK
        timestamptz authorized_at
        text authorization_reason
        integer travel_minutes
    }
    CLIENT_RATE {
        uuid id PK
        uuid service_type_id FK
        numeric hourly_amount
        numeric per_km_amount
        daterange valid_during
    }
    WORKER_RATE {
        uuid id PK
        uuid service_type_id FK
        uuid worker_id FK "nulo = tarifa general"
        numeric hourly_amount
        numeric per_km_amount
        daterange valid_during
    }
    CLIENT_CHARGE {
        uuid id PK
        uuid service_id FK
        integer billed_minutes
        numeric billed_km
        numeric amount_time
        numeric amount_km
        numeric total
        uuid client_rate_id FK "instantánea de la tarifa aplicada"
        varchar status "DRAFT|CONFIRMED"
    }
    WORKER_PAYMENT {
        uuid id PK
        uuid assignment_id FK
        integer paid_minutes
        numeric paid_km
        numeric amount_time
        numeric amount_km
        numeric total
        uuid worker_rate_id FK
        varchar status "DRAFT|CONFIRMED"
    }
    NOTIFICATION {
        uuid id PK
        uuid user_id FK
        uuid assignment_id FK
        varchar kind "REMINDER_24H|..."
        varchar channel "PUSH|EMAIL"
        timestamptz scheduled_for
        timestamptz sent_at
        varchar status "PENDING|SENT|FAILED|CANCELLED"
    }
    DEVICE_TOKEN {
        uuid id PK
        uuid user_id FK
        varchar expo_push_token UK
        varchar platform
    }
    REFRESH_TOKEN {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK
        timestamptz expires_at
        timestamptz revoked_at
    }
    AUDIT_LOG {
        uuid id PK
        timestamptz occurred_at
        uuid actor_user_id
        varchar action
        varchar entity_type
        varchar entity_id
        jsonb changes
    }
```

`AUDIT_LOG` está implementada (migración V2) y carece deliberadamente de claves foráneas.

**Fase 8 (migración V8):** `RATE` (cliente o trabajador; ámbito persona/tipo/general; €/h, €/km, % nocturno y
% festivo; vigencia con **exclusión de solapes** por ámbito), `HOLIDAY`, `SETTLEMENT` (BORRADOR/APROBADA/PAGADA/
ANULADA; `total = lines_total + adjustments_total`), `SETTLEMENT_LINE` (instantánea de minutos, km, tarifa e importes;
**índice único parcial** `(service_id, party) WHERE active`: sin doble contabilización; **trigger** que congela las
líneas fuera de BORRADOR) y `SETTLEMENT_ADJUSTMENT`. Sustituyen a `client_rate`/`worker_rate`/`client_charge`/
`worker_payment` del diseño inicial.

**Fase 7 (migración V7):** estado `REALIZADO` del servicio; `SERVICE_EXECUTION` (una fila por servicio: entrada y
salida reales, quién registró cada una —`TRABAJADOR`/`OFICINA`—, nota; máximo 24 h); `MILEAGE_RECORD` (una fila por
asignación y tipo `DESPLAZAMIENTO`/`SERVICIO`: `km_calculated` + proveedor y minutos, `km_declared`, `km_authorized`
con autor, fecha y motivo obligatorio, `billable_to_client`, `payable_to_worker`, `version`). Un **trigger** impide
cambiar `km_calculated` una vez calculado (regla 3, última defensa). Los km que cuentan son
`COALESCE(km_authorized, km_calculated)`; sin ninguno, el registro está pendiente de revisión.

**Fase 6 (migración V6):** `service_assignment.service_range` (`tstzrange` [inicio, fin)) y restricción
`EXCLUDE USING gist (worker_id WITH =, service_range WITH &&) WHERE status = 'ACTIVA'`: la base de datos impide dos
servicios activos solapados del mismo trabajador (última defensa; el margen de desplazamiento, las ausencias y la
disponibilidad se comprueban en la aplicación con un bloqueo por trabajador `pg_advisory_xact_lock`).

**Fase 5 (migración V5):** `SERVICE_TYPE` (con catálogo inicial), `SERVICE` y `SERVICE_ASSIGNMENT`. Diferencias con el
diseño inicial: estados en español (`PENDIENTE/OFERTADO/ASIGNADO/CANCELADO`); ofertas y asignaciones en una sola tabla
(`source` DIRECTA/OFERTA; `status` PROPUESTA/ACTIVA/RECHAZADA/RETIRADA/ANULADA) en lugar de `SERVICE_OFFER`; índice
único parcial "una asignación ACTIVA por servicio" y "una propuesta abierta por servicio y trabajador"; el servicio
guarda una copia de la dirección. `blocked_range` y la exclusión por solapes llegan en la Fase 6.

**Fase 4 (migración V4):** `CLIENT`, `CARE_RECIPIENT`, `WORKER`, `WORKER_QUALIFICATION`, `WORKER_AVAILABILITY` y
`WORKER_ABSENCE` implementadas. Diferencias con el diseño inicial: la dirección del servicio va en `care_recipient`
(una por persona; `SERVICE_LOCATION` se creará si hace falta más de una); las ausencias son por **días completos**
(`start_date`/`end_date`, Europe/Madrid) con `EXCLUDE USING gist (worker_id, daterange)` para impedir solapes de
ausencias SOLICITADA/APROBADA; la disponibilidad semanal también tiene restricción de exclusión por día. Búsquedas
con la extensión `unaccent` (función `unaccent_lower`). Nada se borra: estado `ACTIVO`/`INACTIVO`.

`APP_USER` y `REFRESH_TOKEN` están implementadas (migración V3). **Simplificación respecto al diseño inicial:** cada usuario
tiene un único rol (`app_user.role`) y los permisos se derivan del rol en código (`Role`), por lo que `ROLE`, `USER_ROLE`,
`PERMISSION` y `ROLE_PERMISSION` no se crean. Si en el futuro se necesitan roles configurables, se añadirán.
`REFRESH_TOKEN` incluye además `family_id` y `revoke_reason` (detección de reutilización).

## Restricciones clave (se crearán en las fases indicadas)

```sql
-- Fase 4 · Regla 2: un trabajador no puede tener dos asignaciones activas con rangos bloqueados solapados
ALTER TABLE service_assignment
  ADD CONSTRAINT no_worker_overlap
  EXCLUDE USING gist (worker_id WITH =, blocked_range WITH &&)
  WHERE (status IN ('ASSIGNED','CONFIRMED','IN_PROGRESS'));

-- Fase 4 · Regla 1: un servicio solo puede tener una asignación activa (gana la primera aceptación)
CREATE UNIQUE INDEX one_active_assignment_per_service
  ON service_assignment (service_id) WHERE status IN ('ASSIGNED','CONFIRMED','IN_PROGRESS');

-- Fase 3 · Tarifas: sin vigencias solapadas por tipo de servicio
ALTER TABLE client_rate
  ADD CONSTRAINT no_client_rate_overlap
  EXCLUDE USING gist (service_type_id WITH =, valid_during WITH &&);

-- Fase 7 · Regla 6: un único recordatorio por asignación y tipo (job idempotente)
CREATE UNIQUE INDEX uq_notification_assignment_kind
  ON notification (assignment_id, kind, channel);

-- Coherencia temporal
ALTER TABLE service ADD CONSTRAINT chk_service_range CHECK (scheduled_end > scheduled_start);
```

### Cómo se cubre la regla 2 (solapes)

`blocked_range` = `service_range` ampliado con el tiempo de desplazamiento previo y posterior. La aplicación
lo calcula al asignar, tomando el tiempo de viaje desde/hasta la asignación vecina (vía `RoutingPort`).
La **validación completa** (incluye ausencias, que viven en otra tabla) se hace en la transacción de asignación
tras bloquear la fila del trabajador (`SELECT … FOR UPDATE`); el `EXCLUDE` garantiza que, aun con peticiones
concurrentes o un fallo de la aplicación, **nunca** queden dos asignaciones activas solapadas.

### Importes separados (reglas 3-5)

`client_charge` y `worker_payment` se calculan de forma independiente con tarifas distintas y guardan la
**instantánea** de minutos, km y tarifa usados, de modo que un cambio posterior de tarifas no altera importes
ya calculados. Los kilómetros facturables son `COALESCE(km_authorized, km_calculated)`; `km_calculated` nunca
se sobrescribe y cada corrección queda en `audit_log`.

## Migraciones existentes

| Versión | Archivo | Contenido |
|---|---|---|
| V1 | `V1__baseline_extensions.sql` | `btree_gist` |
| V2 | `V2__audit_log.sql` | `audit_log` + índices + triggers append-only (bloquean UPDATE/DELETE/TRUNCATE) |
| V3 | `V3__identity.sql` | `app_user`, `refresh_token` |
| V4 | `V4__clients_workers.sql` | `unaccent`, clientes, personas atendidas, trabajadores, cualificaciones, disponibilidad, ausencias |
| V5 | `V5__services.sql` | Tipos de servicio, servicios y asignaciones |
| V6 | `V6__schedule_conflicts.sql` | `service_range` + exclusión de solapes por trabajador |
| V7 | `V7__execution_mileage.sql` | Estado `REALIZADO`, `service_execution`, `mileage_record` + trigger de km calculados inmutables |
| V8 | `V8__rates_settlements.sql` | Tarifas, festivos, liquidaciones, líneas (sin doble contabilización, congeladas) y ajustes |
| V9 | `V9__notifications.sql` | `notification` (avisos en la app): destinatario, tipo, título, texto, enlace, servicio, `read_at`; `UNIQUE (recipient_user_id, dedupe_key)` evita duplicados. Los canales correo y push salen de aquí (V10) |
| V10 | `V10__notification_delivery.sql` | `notification_delivery` (cola de envíos por correo/push con reintentos; `UNIQUE (notification_id, channel)`), `notification_preference`, `push_subscription` |
| V11 | `V11__weekend_rates_payments.sql` | `rate.weekend_hourly_amount`; `settlement_line.weekend_minutes` y `weekend_hourly_amount` (instantánea); `settlement.paid_total`; `settlement_payment` (pagos parciales, inmutables por trigger); tarifa general de cliente 24,20 / 31,19 €/h y 0,50 €/km desde 1-ene-2026 si no había otra |
