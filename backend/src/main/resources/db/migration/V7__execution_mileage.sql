-- V7: horas reales y kilómetros (Fase 7).
-- Regla 5: horas programadas (service.scheduled_*) y reales (service_execution.actual_*) por separado.
-- Regla 3: km calculados por mapas (inmutables) y km autorizados por la oficina (corrección o entrada manual).

-- ------------------------------------------------------------------ estado REALIZADO
ALTER TABLE service DROP CONSTRAINT ck_service_status;
ALTER TABLE service ADD CONSTRAINT ck_service_status
    CHECK (status IN ('PENDIENTE', 'OFERTADO', 'ASIGNADO', 'REALIZADO', 'CANCELADO'));

-- ------------------------------------------------------------------ ejecución (horas reales)
CREATE TABLE service_execution (
    service_id     uuid          PRIMARY KEY REFERENCES service (id),
    assignment_id  uuid          NOT NULL UNIQUE REFERENCES service_assignment (id),
    worker_id      uuid          NOT NULL REFERENCES worker (id),
    actual_start   timestamptz   NOT NULL,
    actual_end     timestamptz,
    start_source   varchar(10)   NOT NULL,
    end_source     varchar(10),
    note           varchar(500),
    created_at     timestamptz   NOT NULL DEFAULT now(),
    updated_at     timestamptz   NOT NULL DEFAULT now(),
    version        bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_execution_source CHECK (start_source IN ('TRABAJADOR', 'OFICINA')
                                          AND (end_source IS NULL OR end_source IN ('TRABAJADOR', 'OFICINA'))),
    CONSTRAINT ck_execution_range  CHECK (actual_end IS NULL
                                          OR (actual_end > actual_start
                                              AND actual_end - actual_start <= interval '24 hours')),
    CONSTRAINT ck_execution_end    CHECK ((actual_end IS NULL) = (end_source IS NULL))
);
CREATE INDEX idx_execution_worker ON service_execution (worker_id, actual_start);

COMMENT ON TABLE service_execution IS
    'Horas reales de un servicio: fichaje del trabajador o registro/corrección de la oficina (auditado).';

-- ------------------------------------------------------------------ kilómetros
CREATE TABLE mileage_record (
    id                    uuid          PRIMARY KEY,
    assignment_id         uuid          NOT NULL REFERENCES service_assignment (id),
    service_id            uuid          NOT NULL REFERENCES service (id),
    worker_id             uuid          NOT NULL REFERENCES worker (id),
    kind                  varchar(20)   NOT NULL,
    origin_address        varchar(420),
    destination_address   varchar(420),
    km_calculated         numeric(8,2),
    travel_minutes        integer,
    routing_provider      varchar(40),
    calculated_at         timestamptz,
    calculation_error     varchar(200),
    km_declared           numeric(8,2),
    declared_at           timestamptz,
    km_authorized         numeric(8,2),
    authorized_by         uuid          REFERENCES app_user (id),
    authorized_at         timestamptz,
    authorization_reason  varchar(500),
    billable_to_client    boolean       NOT NULL,
    payable_to_worker     boolean       NOT NULL,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    version               bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_mileage_kind CHECK (kind IN ('DESPLAZAMIENTO', 'SERVICIO')),
    CONSTRAINT ck_mileage_km   CHECK ((km_calculated IS NULL OR km_calculated BETWEEN 0 AND 2000)
                                      AND (km_declared IS NULL OR km_declared BETWEEN 0 AND 2000)
                                      AND (km_authorized IS NULL OR km_authorized BETWEEN 0 AND 2000)),
    CONSTRAINT ck_mileage_calc CHECK ((km_calculated IS NULL) = (calculated_at IS NULL)),
    CONSTRAINT ck_mileage_auth CHECK ((km_authorized IS NULL) = (authorized_at IS NULL)
                                      AND (km_authorized IS NULL OR authorization_reason IS NOT NULL)),
    CONSTRAINT ux_mileage_assignment_kind UNIQUE (assignment_id, kind)
);
CREATE INDEX idx_mileage_service ON mileage_record (service_id);
CREATE INDEX idx_mileage_worker ON mileage_record (worker_id, created_at);

COMMENT ON COLUMN mileage_record.km_calculated IS
    'Km por mapas. Inmutable una vez calculado (trigger); las correcciones van a km_authorized.';
COMMENT ON COLUMN mileage_record.billable_to_client IS
    'Si estos km se cobran al cliente. Por defecto: desplazamiento entre servicios no; km durante el servicio sí.';

-- Última defensa: km_calculated no se sobrescribe nunca (regla 3)
CREATE FUNCTION mileage_keep_calculated() RETURNS trigger AS $$
BEGIN
    IF OLD.km_calculated IS NOT NULL AND NEW.km_calculated IS DISTINCT FROM OLD.km_calculated THEN
        RAISE EXCEPTION 'km_calculated es inmutable (registro %)', OLD.id
            USING ERRCODE = 'check_violation', CONSTRAINT = 'ck_mileage_calculated_immutable';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_mileage_keep_calculated
    BEFORE UPDATE ON mileage_record
    FOR EACH ROW EXECUTE FUNCTION mileage_keep_calculated();
