-- V10: envío de avisos por correo y push (Fase 9).
-- Patrón «outbox»: el envío se apunta en la misma transacción que el aviso y un proceso lo entrega después,
-- con reintentos. Varias instancias pueden repartir el trabajo con SELECT ... FOR UPDATE SKIP LOCKED.

CREATE TABLE notification_delivery (
    id               uuid         PRIMARY KEY,
    notification_id  uuid         NOT NULL REFERENCES notification (id) ON DELETE CASCADE,
    channel          varchar(10)  NOT NULL CHECK (channel IN ('CORREO', 'PUSH')),
    status           varchar(12)  NOT NULL DEFAULT 'PENDIENTE'
                                  CHECK (status IN ('PENDIENTE', 'ENVIADO', 'FALLIDO', 'CANCELADO')),
    attempts         integer      NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at  timestamptz  NOT NULL,
    last_error       varchar(500),
    sent_at          timestamptz,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    -- Un aviso se entrega una sola vez por canal
    CONSTRAINT ux_delivery_channel UNIQUE (notification_id, channel)
);
CREATE INDEX idx_delivery_due ON notification_delivery (next_attempt_at) WHERE status = 'PENDIENTE';

-- Preferencias de cada persona. Sin fila = valores por defecto (correo sí, push sí si ha activado un dispositivo).
CREATE TABLE notification_preference (
    user_id        uuid          PRIMARY KEY REFERENCES app_user (id) ON DELETE CASCADE,
    email_enabled  boolean       NOT NULL DEFAULT true,
    push_enabled   boolean       NOT NULL DEFAULT true,
    -- Correo alternativo para los avisos (si no, el de la cuenta)
    email          varchar(254),
    updated_at     timestamptz   NOT NULL DEFAULT now()
);

-- Dispositivos (navegadores) con push activado
CREATE TABLE push_subscription (
    id           uuid           PRIMARY KEY,
    user_id      uuid           NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    endpoint     varchar(1000)  NOT NULL UNIQUE,
    p256dh       varchar(200)   NOT NULL,
    auth         varchar(100)   NOT NULL,
    user_agent   varchar(300),
    created_at   timestamptz    NOT NULL DEFAULT now()
);
CREATE INDEX idx_push_subscription_user ON push_subscription (user_id);
