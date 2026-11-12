-- V2: auditoría de modificaciones (regla 10). Tabla append-only.
CREATE TABLE audit_log (
    id            uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    occurred_at   timestamptz  NOT NULL DEFAULT now(),
    actor_user_id uuid,                       -- sin FK: la auditoría debe sobrevivir al borrado de usuarios
    actor_label   varchar(255),               -- email/identificador textual en el momento del evento
    action        varchar(40)  NOT NULL,      -- CREATE, UPDATE, DELETE, LOGIN, ACCESS_DENIED, ...
    entity_type   varchar(100) NOT NULL,
    entity_id     varchar(100),
    changes       jsonb,                      -- {campo: {old, new}}; sin secretos
    request_id    varchar(64),
    ip_address    inet
);

CREATE INDEX idx_audit_log_entity   ON audit_log (entity_type, entity_id, occurred_at DESC);
CREATE INDEX idx_audit_log_actor    ON audit_log (actor_user_id, occurred_at DESC);
CREATE INDEX idx_audit_log_occurred ON audit_log (occurred_at DESC);

CREATE FUNCTION audit_log_block_mutation() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    RAISE EXCEPTION 'audit_log is append-only (% not allowed)', TG_OP
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER trg_audit_log_no_update_delete
    BEFORE UPDATE OR DELETE ON audit_log
    FOR EACH ROW EXECUTE FUNCTION audit_log_block_mutation();

CREATE TRIGGER trg_audit_log_no_truncate
    BEFORE TRUNCATE ON audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION audit_log_block_mutation();

COMMENT ON TABLE audit_log IS 'Registro de auditoría inmutable (solo INSERT).';
