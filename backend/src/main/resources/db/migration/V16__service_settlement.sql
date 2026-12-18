-- V16: liquidación del trabajador por servicio (cálculo automático o importe manual).
-- Reutiliza las liquidaciones existentes: una liquidación de un solo servicio queda marcada con service_id.
-- El importe calculado son sus líneas (instantánea de la tarifa); el importe final, el total. La diferencia se guarda
-- como ajustes con motivo, autor y fecha, así que el cálculo original nunca se pierde.
ALTER TABLE settlement ADD COLUMN service_id uuid REFERENCES service (id);
-- true si la administración fijó el importe final a mano: puede confirmarse aunque el cálculo tenga incidencias
ALTER TABLE settlement ADD COLUMN manual_amount boolean NOT NULL DEFAULT false;

ALTER TABLE settlement ADD CONSTRAINT ck_settlement_service_worker
    CHECK (service_id IS NULL OR (party = 'TRABAJADOR' AND period_from = period_to));

CREATE INDEX idx_settlement_service ON settlement (service_id) WHERE service_id IS NOT NULL;

COMMENT ON COLUMN settlement.service_id IS
    'Liquidación de un único servicio (pago al trabajador); null en las liquidaciones por periodo.';
COMMENT ON COLUMN settlement.manual_amount IS
    'El importe final lo fijó la administración (ajuste con motivo sobre el cálculo automático).';
