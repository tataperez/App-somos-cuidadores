-- Asistencia hospitalaria por periodos: la oficina programa un periodo (paciente, trabajador, inicio, fin previsto
-- y turno diario) y se genera un servicio por día. Así las horas reales, la facturación, la liquidación y los
-- informes funcionan igual que con cualquier servicio, sin contar nada dos veces.
CREATE TABLE care_period (
    id                uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    care_recipient_id uuid          NOT NULL REFERENCES care_recipient (id),
    client_id         uuid          NOT NULL REFERENCES client (id),
    service_type_id   uuid          NOT NULL REFERENCES service_type (id),
    worker_id         uuid          REFERENCES worker (id),          -- sin trabajador: pendiente de asignar
    start_date        date          NOT NULL,
    expected_end_date date          NOT NULL,                        -- fin previsto (se puede prorrogar o adelantar)
    actual_end_date   date,                                          -- al confirmar la finalización
    shift_start       time          NOT NULL,
    shift_end         time          NOT NULL,                        -- menor que el inicio: turno de noche
    place             varchar(420)  NOT NULL,                        -- hospital, planta, habitación...
    notes             varchar(2000),
    status            varchar(20)   NOT NULL DEFAULT 'ACTIVO',
    created_by        uuid,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    version           bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_period_status CHECK (status IN ('ACTIVO', 'FINALIZADO')),
    CONSTRAINT ck_period_dates  CHECK (expected_end_date >= start_date),
    CONSTRAINT ck_period_end    CHECK ((status = 'FINALIZADO') = (actual_end_date IS NOT NULL)),
    CONSTRAINT ck_period_shift  CHECK (shift_start <> shift_end)
);
CREATE INDEX idx_period_status_end ON care_period (status, expected_end_date);
CREATE INDEX idx_period_recipient  ON care_period (care_recipient_id);

-- Historial del periodo: alta, prórrogas, cambios de fecha, cambios de trabajador, «mantener» y finalización.
-- Nunca se borra ni se modifica.
CREATE TABLE care_period_event (
    id             uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    seq            bigint        GENERATED ALWAYS AS IDENTITY,   -- orden en que se registraron
    period_id      uuid          NOT NULL REFERENCES care_period (id),
    kind           varchar(30)   NOT NULL,
    previous_end   date,
    new_end        date,
    worker_id      uuid          REFERENCES worker (id),
    note           varchar(500),
    actor_user_id  uuid,
    created_at     timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT ck_period_event_kind CHECK (kind IN ('ALTA', 'PRORROGA', 'CAMBIO_FIN', 'TRABAJADOR_ASIGNADO',
                                                    'TRABAJADOR_RETIRADO', 'MANTENER', 'FINALIZADO'))
);
CREATE INDEX idx_period_event ON care_period_event (period_id, seq);

-- Cada día del periodo es un servicio normal, enlazado a su periodo (un día por fecha)
ALTER TABLE service ADD COLUMN care_period_id uuid REFERENCES care_period (id);
ALTER TABLE service ADD COLUMN period_day date;
ALTER TABLE service ADD CONSTRAINT ck_service_period CHECK ((care_period_id IS NULL) = (period_day IS NULL));
CREATE UNIQUE INDEX ux_service_period_day ON service (care_period_id, period_day)
    WHERE care_period_id IS NOT NULL AND status <> 'CANCELADO';
