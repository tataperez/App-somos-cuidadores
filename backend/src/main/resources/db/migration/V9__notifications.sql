-- V9: avisos dentro de la aplicación (servicios disponibles, asignaciones, confirmaciones).
-- Son la fuente única de avisos: en la Fase 9 el correo y el push al móvil saldrán de esta misma tabla.

CREATE TABLE notification (
    id                 uuid          PRIMARY KEY,
    recipient_user_id  uuid          NOT NULL REFERENCES app_user (id),
    kind               varchar(40)   NOT NULL,
    title              varchar(200)  NOT NULL,
    body               varchar(1000) NOT NULL,
    link               varchar(300),
    service_id         uuid          REFERENCES service (id),
    dedupe_key         varchar(200)  NOT NULL,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    read_at            timestamptz,
    -- Idempotente: el mismo aviso nunca llega dos veces a la misma persona
    CONSTRAINT ux_notification_dedupe UNIQUE (recipient_user_id, dedupe_key)
);
CREATE INDEX idx_notification_recipient ON notification (recipient_user_id, created_at DESC);
CREATE INDEX idx_notification_unread ON notification (recipient_user_id) WHERE read_at IS NULL;
