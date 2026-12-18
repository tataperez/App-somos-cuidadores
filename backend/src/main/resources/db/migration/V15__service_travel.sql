-- Desplazamiento del trabajador hasta el punto de recogida: «Iniciar desplazamiento» y «He llegado», con GPS.
-- Las horas las pone el servidor (o el móvil si fue sin conexión, con la hora de llegada al servidor anotada).
-- Los km por GPS son un CONTROL: lo que se paga es la distancia de la ruta (regla de la empresa).

CREATE TABLE service_travel (
    service_id         uuid          PRIMARY KEY REFERENCES service (id),
    assignment_id      uuid          NOT NULL REFERENCES service_assignment (id),
    worker_id          uuid          NOT NULL REFERENCES worker (id),
    started_at         timestamptz   NOT NULL,
    started_synced_at  timestamptz,
    start_lat          numeric(9,6),
    start_lng          numeric(9,6),
    start_accuracy_m   numeric(7,1),
    arrived_at         timestamptz,
    arrived_synced_at  timestamptz,
    arrival_lat        numeric(9,6),
    arrival_lng        numeric(9,6),
    arrival_accuracy_m numeric(7,1),
    gps_km             numeric(8,3)  NOT NULL DEFAULT 0,
    gps_points         integer       NOT NULL DEFAULT 0,
    gps_rejected       integer       NOT NULL DEFAULT 0,
    -- Tramos sin puntos de más de 3 min (pantalla bloqueada, sin cobertura): los km GPS pueden quedarse cortos
    gps_gaps           integer       NOT NULL DEFAULT 0,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    version            bigint        NOT NULL DEFAULT 0,
    CONSTRAINT ck_travel_order CHECK (arrived_at IS NULL OR arrived_at >= started_at),
    CONSTRAINT ck_travel_coords CHECK (
        (start_lat IS NULL OR start_lat BETWEEN -90 AND 90) AND (start_lng IS NULL OR start_lng BETWEEN -180 AND 180)
        AND (arrival_lat IS NULL OR arrival_lat BETWEEN -90 AND 90)
        AND (arrival_lng IS NULL OR arrival_lng BETWEEN -180 AND 180)),
    CONSTRAINT ck_travel_km CHECK (gps_km >= 0 AND gps_points >= 0 AND gps_rejected >= 0 AND gps_gaps >= 0)
);
CREATE INDEX idx_travel_worker ON service_travel (worker_id, started_at);

-- Puntos GPS aceptados (tras los filtros de calidad), solo entre «Iniciar desplazamiento» y «He llegado».
-- Minimización: no se guardan los rechazados, solo su número.
CREATE TABLE travel_point (
    service_id   uuid          NOT NULL REFERENCES service_travel (service_id) ON DELETE CASCADE,
    recorded_at  timestamptz   NOT NULL,
    lat          numeric(9,6)  NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lng          numeric(9,6)  NOT NULL CHECK (lng BETWEEN -180 AND 180),
    accuracy_m   numeric(7,1)  NOT NULL CHECK (accuracy_m >= 0),
    PRIMARY KEY (service_id, recorded_at)
);

-- Aviso de geolocalización (art. 90 LOPDGDD): constancia de que el trabajador fue informado antes del primer uso.
CREATE TABLE location_notice_ack (
    worker_id       uuid          NOT NULL REFERENCES worker (id),
    notice_version  varchar(20)   NOT NULL,
    accepted_at     timestamptz   NOT NULL,
    PRIMARY KEY (worker_id, notice_version)
);
