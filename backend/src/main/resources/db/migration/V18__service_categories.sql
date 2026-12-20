-- Grupos de servicio: casas, traslados y asistencia hospitalaria tienen tarifas estándar propias.
ALTER TABLE service_type ADD COLUMN category varchar(15) NOT NULL DEFAULT 'OTRO'
    CONSTRAINT ck_service_type_category CHECK (category IN ('CASA', 'TRASLADO', 'HOSPITALARIA', 'OTRO'));

-- Tipos de partida de cada grupo (editables y desactivables desde «Tipos de servicio»)
INSERT INTO service_type (code, name, category) VALUES
    ('SERVICIO_CASA',            'Servicio de casa',          'CASA'),
    ('TRASLADO',                 'Traslado',                  'TRASLADO'),
    ('ASISTENCIA_HOSPITALARIA',  'Asistencia hospitalaria',   'HOSPITALARIA')
ON CONFLICT (code) DO UPDATE SET category = EXCLUDED.category;
UPDATE service_type SET category = 'CASA' WHERE code = 'AYUDA_DOMICILIO' AND category = 'OTRO';
UPDATE service_type SET category = 'TRASLADO' WHERE code = 'ACOMPANAMIENTO_MEDICO' AND category = 'OTRO';

-- Tarifa por grupo: entre la del tipo concreto y la general. Un tipo concreto y un grupo no van juntos.
ALTER TABLE rate ADD COLUMN service_category varchar(15)
    CONSTRAINT ck_rate_category CHECK (service_category IN ('CASA', 'TRASLADO', 'HOSPITALARIA', 'OTRO'));
ALTER TABLE rate ADD CONSTRAINT ck_rate_type_or_category CHECK (service_type_id IS NULL OR service_category IS NULL);
ALTER TABLE rate DROP CONSTRAINT ex_rate_overlap;
ALTER TABLE rate ADD CONSTRAINT ex_rate_overlap EXCLUDE USING gist (
    party WITH =,
    (coalesce(client_id, worker_id, '00000000-0000-0000-0000-000000000000'::uuid)) WITH =,
    (coalesce(service_type_id, '00000000-0000-0000-0000-000000000000'::uuid)) WITH =,
    (coalesce(service_category, '')) WITH =,
    daterange(valid_from, valid_to, '[]') WITH &&);
