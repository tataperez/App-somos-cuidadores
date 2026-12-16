-- Finalización de servicios desde el móvil (con o sin conexión) y aviso por correo al cliente.

-- ------------------------------------------------------------------ fichajes sin conexión
-- Si el trabajador fichó sin conexión, la hora es la del momento en que pulsó (guardada en el móvil) y aquí queda
-- cuándo llegó al servidor. Nulo = fichaje en línea (hora del servidor). Solo aplica a horas del trabajador.
ALTER TABLE service_execution
    ADD COLUMN start_synced_at timestamptz,
    ADD COLUMN end_synced_at   timestamptz;
ALTER TABLE service_execution ADD CONSTRAINT ck_execution_synced CHECK (
    (start_synced_at IS NULL OR (start_source = 'TRABAJADOR' AND start_synced_at >= actual_start))
    AND (end_synced_at IS NULL OR (end_source = 'TRABAJADOR' AND end_synced_at >= actual_end)));

-- ------------------------------------------------------------------ aviso al cliente
-- Consentimiento expreso: por defecto el cliente no recibe correos.
ALTER TABLE client ADD COLUMN notify_completion_email boolean NOT NULL DEFAULT false;

-- Correos a personas sin cuenta en la app (clientes). Misma lógica de reintentos que notification_delivery.
CREATE TABLE contact_email (
    id               uuid          PRIMARY KEY,
    to_email         varchar(254)  NOT NULL,
    to_name          varchar(200)  NOT NULL,
    subject          varchar(200)  NOT NULL,
    body             varchar(2000) NOT NULL,
    service_id       uuid          REFERENCES service (id),
    dedupe_key       varchar(200)  NOT NULL,
    status           varchar(12)   NOT NULL DEFAULT 'PENDIENTE'
                                   CHECK (status IN ('PENDIENTE', 'ENVIADO', 'FALLIDO', 'CANCELADO')),
    attempts         integer       NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at  timestamptz   NOT NULL,
    last_error       varchar(500),
    sent_at          timestamptz,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    -- Idempotente: el mismo hecho nunca genera dos correos a la misma dirección
    CONSTRAINT ux_contact_email_dedupe UNIQUE (to_email, dedupe_key)
);
CREATE INDEX idx_contact_email_due ON contact_email (next_attempt_at) WHERE status = 'PENDIENTE';
