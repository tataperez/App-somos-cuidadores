-- V3: identidad (Fase 3). Usuarios con un único rol y refresh tokens rotatorios.
-- Los códigos de rol y de estado van en español (decisión D4); tablas y columnas en inglés.

CREATE TABLE app_user (
    id                    uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    email                 varchar(254) NOT NULL,          -- se guarda normalizado (minúsculas, sin espacios)
    full_name             varchar(200) NOT NULL,
    password_hash         varchar(255) NOT NULL,          -- BCrypt; nunca la contraseña
    role                  varchar(20)  NOT NULL,
    status                varchar(20)  NOT NULL DEFAULT 'ACTIVO',
    failed_login_attempts integer      NOT NULL DEFAULT 0,
    locked_until          timestamptz,
    last_login_at         timestamptz,
    password_changed_at   timestamptz  NOT NULL DEFAULT now(),
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    version               bigint       NOT NULL DEFAULT 0, -- bloqueo optimista
    CONSTRAINT ck_app_user_role   CHECK (role IN ('ADMINISTRADOR', 'COORDINADOR', 'TRABAJADOR')),
    CONSTRAINT ck_app_user_status CHECK (status IN ('ACTIVO', 'DESACTIVADO')),
    CONSTRAINT ck_app_user_email  CHECK (email = lower(btrim(email)) AND email LIKE '%_@_%'),
    CONSTRAINT ck_app_user_failed CHECK (failed_login_attempts >= 0)
);

CREATE UNIQUE INDEX ux_app_user_email ON app_user (email);

COMMENT ON TABLE app_user IS 'Usuarios de la aplicación (administración, coordinación y trabajadores).';

CREATE TABLE refresh_token (
    id            uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       uuid        NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    token_hash    varchar(64) NOT NULL,                    -- SHA-256 en hexadecimal; nunca el token
    family_id     uuid        NOT NULL,                    -- cadena de rotación de un mismo inicio de sesión
    issued_at     timestamptz NOT NULL,
    expires_at    timestamptz NOT NULL,
    revoked_at    timestamptz,
    revoke_reason varchar(30),
    CONSTRAINT ck_refresh_token_reason CHECK (revoke_reason IN
        ('ROTADO', 'CIERRE_SESION', 'REUTILIZACION', 'CAMBIO_CUENTA')),
    CONSTRAINT ck_refresh_token_revoked CHECK ((revoked_at IS NULL) = (revoke_reason IS NULL)),
    CONSTRAINT ck_refresh_token_expiry CHECK (expires_at > issued_at)
);

CREATE UNIQUE INDEX ux_refresh_token_hash ON refresh_token (token_hash);
CREATE INDEX idx_refresh_token_user   ON refresh_token (user_id);
CREATE INDEX idx_refresh_token_family ON refresh_token (family_id);

COMMENT ON TABLE refresh_token IS 'Refresh tokens rotatorios. Reutilizar uno ya rotado revoca toda su familia.';
