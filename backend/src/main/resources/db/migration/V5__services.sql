-- V5: servicios y asignaciones (Fase 5). Los servicios no se borran: se cancelan.

CREATE TABLE service_type (
    id         uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    code       varchar(40)  NOT NULL UNIQUE,
    name       varchar(120) NOT NULL,
    active     boolean      NOT NULL DEFAULT true,
    created_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_service_type_code CHECK (code ~ '^[A-Z0-9_]{2,40}$')
);

-- Catálogo inicial (editable desde la aplicación)
INSERT INTO service_type (code, name) VALUES
    ('ACOMPANAMIENTO',         'Acompañamiento'),
    ('HIGIENE_PERSONAL',       'Aseo e higiene personal'),
    ('AYUDA_DOMICILIO',        'Ayuda en el domicilio'),
    ('ACOMPANAMIENTO_MEDICO',  'Acompañamiento a citas médicas'),
    ('RESPIRO_FAMILIAR',       'Respiro familiar'),
    ('NOCHE',                  'Acompañamiento nocturno');

CREATE TABLE service (
    id                uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    care_recipient_id uuid          NOT NULL REFERENCES care_recipient (id),
    client_id         uuid          NOT NULL REFERENCES client (id),
    service_type_id   uuid          NOT NULL REFERENCES service_type (id),
    scheduled_start   timestamptz   NOT NULL,
    scheduled_end     timestamptz   NOT NULL,
    address           varchar(420)  NOT NULL,   -- copia de la dirección al programar (historial fiable)
    instructions      varchar(2000),
    status            varchar(20)   NOT NULL DEFAULT 'PENDIENTE',
    cancel_reason     varchar(500),
    cancelled_at      timestamptz,
    created_by        uuid,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    version           bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_service_status CHECK (status IN ('PENDIENTE', 'OFERTADO', 'ASIGNADO', 'CANCELADO')),
    CONSTRAINT ck_service_range  CHECK (scheduled_end > scheduled_start
                                        AND scheduled_end - scheduled_start <= interval '24 hours'),
    CONSTRAINT ck_service_cancel CHECK ((status = 'CANCELADO') = (cancelled_at IS NOT NULL))
);
CREATE INDEX idx_service_start     ON service (scheduled_start);
CREATE INDEX idx_service_recipient ON service (care_recipient_id, scheduled_start);
CREATE INDEX idx_service_client    ON service (client_id, scheduled_start);

-- Asignaciones y propuestas. ACTIVA = el trabajador hará el servicio.
--   DIRECTA: la oficina asigna → ACTIVA.
--   OFERTA:  la oficina propone a uno o varios → PROPUESTA → ACEPTADA (pasa a ACTIVA) / RECHAZADA / RETIRADA.
CREATE TABLE service_assignment (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    service_id    uuid        NOT NULL REFERENCES service (id),
    worker_id     uuid        NOT NULL REFERENCES worker (id),
    source        varchar(20) NOT NULL,
    status        varchar(20) NOT NULL,
    response_note varchar(500),
    responded_at  timestamptz,
    created_by    uuid,
    created_at    timestamptz NOT NULL DEFAULT now(),
    closed_at     timestamptz,
    CONSTRAINT ck_assignment_source CHECK (source IN ('DIRECTA', 'OFERTA')),
    CONSTRAINT ck_assignment_status CHECK (status IN ('PROPUESTA', 'ACTIVA', 'RECHAZADA', 'RETIRADA', 'ANULADA'))
);
-- Regla 1: un servicio solo puede tener una asignación activa (gana la primera aceptación)
CREATE UNIQUE INDEX ux_one_active_assignment ON service_assignment (service_id) WHERE status = 'ACTIVA';
-- Sin propuestas duplicadas pendientes al mismo trabajador
CREATE UNIQUE INDEX ux_one_open_proposal ON service_assignment (service_id, worker_id) WHERE status = 'PROPUESTA';
CREATE INDEX idx_assignment_worker ON service_assignment (worker_id, status);
CREATE INDEX idx_assignment_service ON service_assignment (service_id);
