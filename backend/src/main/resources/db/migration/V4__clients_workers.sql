-- V4: clientes, personas atendidas y trabajadores (Fase 4).
-- Nada se borra: los registros se desactivan (estado INACTIVO) para conservar el historial.

-- Búsqueda sin distinguir mayúsculas ni acentos ("jose" encuentra "José"). unaccent es una extensión
-- "trusted" desde PostgreSQL 13: la puede crear el propietario de la base de datos.
CREATE EXTENSION IF NOT EXISTS unaccent;
CREATE FUNCTION unaccent_lower(text) RETURNS text
    LANGUAGE sql IMMUTABLE PARALLEL SAFE STRICT
    AS $$ SELECT lower(public.unaccent('public.unaccent'::regdictionary, $1)) $$;

-- ------------------------------------------------------------------ clientes
-- Cliente = quien contrata y paga. Puede ser distinto de la persona atendida (p. ej. una hija que contrata
-- el cuidado de su madre) o la misma persona.
CREATE TABLE client (
    id              uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name       varchar(200) NOT NULL,
    tax_id          varchar(20),                     -- DNI/NIE/CIF normalizado (opcional al dar de alta)
    email           varchar(254),
    phone           varchar(20),
    billing_address varchar(300),
    notes           varchar(2000),
    status          varchar(20)  NOT NULL DEFAULT 'ACTIVO',
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    version         bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_client_status CHECK (status IN ('ACTIVO', 'INACTIVO')),
    CONSTRAINT ck_client_name   CHECK (btrim(full_name) <> '')
);
CREATE UNIQUE INDEX ux_client_tax_id ON client (tax_id) WHERE tax_id IS NOT NULL;
CREATE INDEX idx_client_name ON client (lower(full_name));

-- Persona mayor atendida. Su dirección es donde se presta el servicio.
CREATE TABLE care_recipient (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    client_id   uuid         NOT NULL REFERENCES client (id),
    full_name   varchar(200) NOT NULL,
    birth_date  date,
    phone       varchar(20),
    address     varchar(300) NOT NULL,
    postal_code varchar(10),
    city        varchar(100),
    care_notes  varchar(4000),                       -- DATO DE SALUD (RGPD art. 9): acceso restringido
    status      varchar(20)  NOT NULL DEFAULT 'ACTIVO',
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    version     bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_care_recipient_status CHECK (status IN ('ACTIVO', 'INACTIVO')),
    CONSTRAINT ck_care_recipient_name   CHECK (btrim(full_name) <> ''),
    CONSTRAINT ck_care_recipient_birth  CHECK (birth_date IS NULL OR birth_date > DATE '1900-01-01')
);
CREATE INDEX idx_care_recipient_client ON care_recipient (client_id);
COMMENT ON COLUMN care_recipient.care_notes IS 'Dato de salud (categoría especial RGPD). Solo personal autorizado.';

-- ------------------------------------------------------------------ trabajadores
CREATE TABLE worker (
    id         uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    uuid         UNIQUE REFERENCES app_user (id),   -- acceso a la app (opcional)
    full_name  varchar(200) NOT NULL,
    tax_id     varchar(20)  NOT NULL,                          -- DNI/NIE normalizado
    email      varchar(254),
    phone      varchar(20),
    address    varchar(300),
    city       varchar(100),
    notes      varchar(2000),
    status     varchar(20)  NOT NULL DEFAULT 'ACTIVO',
    created_at timestamptz  NOT NULL DEFAULT now(),
    updated_at timestamptz  NOT NULL DEFAULT now(),
    version    bigint       NOT NULL DEFAULT 0,
    CONSTRAINT ck_worker_status CHECK (status IN ('ACTIVO', 'INACTIVO')),
    CONSTRAINT ck_worker_name   CHECK (btrim(full_name) <> '')
);
CREATE UNIQUE INDEX ux_worker_tax_id ON worker (tax_id);
CREATE INDEX idx_worker_name ON worker (lower(full_name));

-- Habilitaciones: titulaciones, certificados y permisos (con caducidad opcional)
CREATE TABLE worker_qualification (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id   uuid         NOT NULL REFERENCES worker (id),
    type        varchar(40)  NOT NULL,
    description varchar(200),
    issued_on   date,
    expires_on  date,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_qualification_type CHECK (type IN (
        'TITULO_TAPSD', 'CERTIFICADO_SOCIOSANITARIO', 'TCAE', 'PRIMEROS_AUXILIOS',
        'MANIPULADOR_ALIMENTOS', 'CARNE_CONDUCIR', 'OTRA')),
    CONSTRAINT ck_qualification_dates CHECK (expires_on IS NULL OR issued_on IS NULL OR expires_on >= issued_on)
);
CREATE INDEX idx_qualification_worker ON worker_qualification (worker_id);

-- Disponibilidad semanal habitual (hora local Europe/Madrid). 1 = lunes ... 7 = domingo (ISO-8601)
CREATE TABLE worker_availability (
    id          uuid     PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id   uuid     NOT NULL REFERENCES worker (id),
    day_of_week integer  NOT NULL,
    start_time  time     NOT NULL,
    end_time    time     NOT NULL,
    CONSTRAINT ck_availability_day   CHECK (day_of_week BETWEEN 1 AND 7),
    CONSTRAINT ck_availability_range CHECK (end_time > start_time),
    -- Dos franjas del mismo día no pueden solaparse (se permite que una empiece donde acaba otra)
    CONSTRAINT ex_availability_overlap EXCLUDE USING gist (
        worker_id WITH =, day_of_week WITH =,
        tsrange(DATE '2000-01-01' + start_time, DATE '2000-01-01' + end_time, '[)') WITH &&)
);

-- Ausencias por días completos (fechas en Europe/Madrid, ambos extremos incluidos)
CREATE TABLE worker_absence (
    id           uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    worker_id    uuid        NOT NULL REFERENCES worker (id),
    type         varchar(20) NOT NULL,
    start_date   date        NOT NULL,
    end_date     date        NOT NULL,
    status       varchar(20) NOT NULL,
    reason       varchar(500),
    requested_by uuid,                      -- usuario que la registró (sin FK: auditoría)
    decided_by   uuid,
    decided_at   timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    version      bigint      NOT NULL DEFAULT 0,
    CONSTRAINT ck_absence_type   CHECK (type IN ('VACACIONES', 'BAJA_MEDICA', 'ASUNTOS_PROPIOS', 'OTRA')),
    CONSTRAINT ck_absence_status CHECK (status IN ('SOLICITADA', 'APROBADA', 'RECHAZADA', 'CANCELADA')),
    CONSTRAINT ck_absence_range  CHECK (end_date >= start_date),
    -- Última defensa ante concurrencia: un trabajador no puede tener dos ausencias vigentes solapadas
    CONSTRAINT ex_absence_overlap EXCLUDE USING gist (
        worker_id WITH =, daterange(start_date, end_date, '[]') WITH &&)
        WHERE (status IN ('SOLICITADA', 'APROBADA'))
);
CREATE INDEX idx_absence_worker ON worker_absence (worker_id, start_date);
CREATE INDEX idx_absence_pending ON worker_absence (created_at) WHERE status = 'SOLICITADA';
