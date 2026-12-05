-- V11: facturación de servicios por tiempo trabajado y km.
--  * Precio por hora propio para sábados, domingos y festivos (hasta ahora solo había un % de suplemento).
--  * La instantánea de cada línea guarda también los minutos de fin de semana y el precio aplicado.
--  * Pagos recibidos (clientes) y pagos realizados (trabajadores), también parciales: de ahí salen las cuentas por
--    cobrar. Una liquidación pasa a PAGADA cuando lo pagado cubre el total.

ALTER TABLE rate ADD COLUMN weekend_hourly_amount numeric(10,2)
    CONSTRAINT ck_rate_weekend CHECK (weekend_hourly_amount BETWEEN 0 AND 1000);
COMMENT ON COLUMN rate.weekend_hourly_amount IS
    'Precio por hora de sábados, domingos y festivos. Si es nulo se usa el precio general más el % de festivo.';

ALTER TABLE settlement_line
    ADD COLUMN weekend_minutes        integer       NOT NULL DEFAULT 0 CHECK (weekend_minutes >= 0),
    ADD COLUMN weekend_hourly_amount  numeric(10,2);

ALTER TABLE settlement ADD COLUMN paid_total numeric(12,2) NOT NULL DEFAULT 0;
UPDATE settlement SET paid_total = total WHERE status = 'PAGADA';

CREATE TABLE settlement_payment (
    id             uuid           PRIMARY KEY,
    settlement_id  uuid           NOT NULL REFERENCES settlement (id),
    amount         numeric(12,2)  NOT NULL CHECK (amount > 0),
    paid_on        date           NOT NULL,
    method         varchar(15)    NOT NULL
                                  CHECK (method IN ('TRANSFERENCIA', 'DOMICILIACION', 'BIZUM', 'EFECTIVO', 'TARJETA', 'OTRO')),
    reference      varchar(120),
    created_by     uuid,
    created_at     timestamptz    NOT NULL DEFAULT now()
);
CREATE INDEX idx_settlement_payment_settlement ON settlement_payment (settlement_id);
CREATE INDEX idx_settlement_payment_day ON settlement_payment (paid_on);

-- Los pagos son un registro contable: no se modifican ni se borran
CREATE FUNCTION settlement_payment_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Los pagos registrados no se pueden modificar ni borrar';
END;
$$ LANGUAGE plpgsql;
CREATE TRIGGER settlement_payment_immutable BEFORE UPDATE OR DELETE ON settlement_payment
    FOR EACH ROW EXECUTE FUNCTION settlement_payment_immutable();

-- Tarifa general de cobro al cliente: 24,20 €/h de lunes a viernes, 31,19 €/h sábados, domingos y festivos,
-- 0,50 €/km. Solo si no hay ya otra tarifa general de cliente vigente en esas fechas (se puede cambiar en «Tarifas»).
INSERT INTO rate (id, party, hourly_amount, weekend_hourly_amount, per_km_amount, valid_from)
SELECT '7a0c1e5e-2b1f-4a51-9c3e-000000000001'::uuid, 'CLIENTE', 24.20, 31.19, 0.500, DATE '2026-01-01'
WHERE NOT EXISTS (
    SELECT 1 FROM rate
    WHERE party = 'CLIENTE' AND client_id IS NULL AND service_type_id IS NULL
      AND daterange(valid_from, valid_to, '[]') && daterange(DATE '2026-01-01', NULL, '[]'));
