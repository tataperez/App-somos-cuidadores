-- V8: tarifas y liquidaciones (Fase 8).
-- Regla 4: importes de cliente y de trabajador por separado, con tarifas distintas y vigencias.
-- Las liquidaciones guardan una INSTANTÁNEA de minutos, km y tarifa aplicada: cambiar una tarifa después no altera
-- lo ya liquidado. Un servicio no puede estar en dos liquidaciones activas del mismo tipo.

-- ------------------------------------------------------------------ tarifas
CREATE TABLE rate (
    id               uuid          PRIMARY KEY,
    party            varchar(12)   NOT NULL,
    client_id        uuid          REFERENCES client (id),
    worker_id        uuid          REFERENCES worker (id),
    service_type_id  uuid          REFERENCES service_type (id),
    hourly_amount    numeric(10,2) NOT NULL,
    per_km_amount    numeric(8,3)  NOT NULL,
    night_pct        numeric(5,2)  NOT NULL DEFAULT 0,
    holiday_pct      numeric(5,2)  NOT NULL DEFAULT 0,
    valid_from       date          NOT NULL,
    valid_to         date,
    created_by       uuid,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    version          bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_rate_party   CHECK ((party = 'CLIENTE' AND worker_id IS NULL)
                                      OR (party = 'TRABAJADOR' AND client_id IS NULL)),
    CONSTRAINT ck_rate_amounts CHECK (hourly_amount BETWEEN 0 AND 1000 AND per_km_amount BETWEEN 0 AND 10
                                      AND night_pct BETWEEN 0 AND 200 AND holiday_pct BETWEEN 0 AND 200),
    CONSTRAINT ck_rate_valid   CHECK (valid_to IS NULL OR valid_to >= valid_from),
    -- Dos tarifas con el mismo ámbito no pueden estar vigentes a la vez
    CONSTRAINT ex_rate_overlap EXCLUDE USING gist (
        party WITH =,
        (coalesce(client_id, worker_id, '00000000-0000-0000-0000-000000000000'::uuid)) WITH =,
        (coalesce(service_type_id, '00000000-0000-0000-0000-000000000000'::uuid)) WITH =,
        daterange(valid_from, valid_to, '[]') WITH &&)
);

COMMENT ON TABLE rate IS
    'Tarifa por hora y por km con suplementos (% nocturno 22-06 h, % domingo/festivo). Ámbito: general, por tipo de '
    'servicio, por cliente/trabajador o ambos; se aplica la más específica vigente el día del servicio.';

CREATE TABLE holiday (
    day         date          PRIMARY KEY,
    name        varchar(120)  NOT NULL,
    created_at  timestamptz   NOT NULL DEFAULT now()
);

-- ------------------------------------------------------------------ liquidaciones (trabajador) y cobros (cliente)
CREATE TABLE settlement (
    id                 uuid          PRIMARY KEY,
    party              varchar(12)   NOT NULL,
    client_id          uuid          REFERENCES client (id),
    worker_id          uuid          REFERENCES worker (id),
    period_from        date          NOT NULL,
    period_to          date          NOT NULL,
    status             varchar(12)   NOT NULL,
    lines_total        numeric(12,2) NOT NULL DEFAULT 0,
    adjustments_total  numeric(12,2) NOT NULL DEFAULT 0,
    total              numeric(12,2) NOT NULL DEFAULT 0,
    created_by         uuid,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    approved_by        uuid,
    approved_at        timestamptz,
    paid_at            timestamptz,
    cancelled_at       timestamptz,
    cancel_reason      varchar(500),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    version            bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_settlement_party  CHECK ((party = 'CLIENTE' AND client_id IS NOT NULL AND worker_id IS NULL)
                                           OR (party = 'TRABAJADOR' AND worker_id IS NOT NULL AND client_id IS NULL)),
    CONSTRAINT ck_settlement_status CHECK (status IN ('BORRADOR', 'APROBADA', 'PAGADA', 'ANULADA')),
    CONSTRAINT ck_settlement_period CHECK (period_to >= period_from),
    CONSTRAINT ck_settlement_total  CHECK (total = lines_total + adjustments_total)
);
CREATE INDEX idx_settlement_party ON settlement (party, status, period_from);

CREATE TABLE settlement_line (
    id                 uuid          PRIMARY KEY,
    settlement_id      uuid          NOT NULL REFERENCES settlement (id),
    party              varchar(12)   NOT NULL,
    service_id         uuid          NOT NULL REFERENCES service (id),
    assignment_id      uuid          NOT NULL REFERENCES service_assignment (id),
    active             boolean       NOT NULL DEFAULT true,
    service_start      timestamptz   NOT NULL,
    label              varchar(300)  NOT NULL,
    minutes            integer       NOT NULL CHECK (minutes >= 0),
    night_minutes      integer       NOT NULL DEFAULT 0,
    holiday_minutes    integer       NOT NULL DEFAULT 0,
    rate_id            uuid          REFERENCES rate (id),
    hourly_amount      numeric(10,2),
    per_km_amount      numeric(8,3),
    night_pct          numeric(5,2),
    holiday_pct        numeric(5,2),
    base_amount        numeric(12,2) NOT NULL DEFAULT 0,
    supplement_amount  numeric(12,2) NOT NULL DEFAULT 0,
    km                 numeric(8,2)  NOT NULL DEFAULT 0,
    km_amount          numeric(12,2) NOT NULL DEFAULT 0,
    total              numeric(12,2) NOT NULL DEFAULT 0,
    issues             varchar(500)
);
CREATE INDEX idx_settlement_line_settlement ON settlement_line (settlement_id);
-- Sin doble contabilización: cada servicio, como mucho en una liquidación activa de cada tipo
CREATE UNIQUE INDEX ux_settlement_line_service ON settlement_line (service_id, party) WHERE active;

CREATE TABLE settlement_adjustment (
    id             uuid          PRIMARY KEY,
    settlement_id  uuid          NOT NULL REFERENCES settlement (id),
    amount         numeric(12,2) NOT NULL CHECK (amount <> 0),
    reason         varchar(500)  NOT NULL,
    created_by     uuid,
    created_at     timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_settlement_adjustment ON settlement_adjustment (settlement_id);

-- Última defensa de la instantánea: las líneas de una liquidación aprobada, pagada o anulada no se borran ni se
-- modifican (solo puede desactivarse la línea al anular, para liberar el servicio).
CREATE FUNCTION settlement_line_frozen() RETURNS trigger AS $$
DECLARE
    st varchar(12);
BEGIN
    SELECT status INTO st FROM settlement WHERE id = OLD.settlement_id;
    IF st <> 'BORRADOR' THEN
        IF TG_OP = 'DELETE'
           OR (to_jsonb(NEW) - 'active') IS DISTINCT FROM (to_jsonb(OLD) - 'active') THEN
            RAISE EXCEPTION 'La liquidación % no está en borrador: sus líneas no se modifican', OLD.settlement_id
                USING ERRCODE = 'check_violation', CONSTRAINT = 'ck_settlement_line_frozen';
        END IF;
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_settlement_line_frozen
    BEFORE UPDATE OR DELETE ON settlement_line
    FOR EACH ROW EXECUTE FUNCTION settlement_line_frozen();
