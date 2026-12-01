-- Autenticación propia de los administradores de Management (login, MFA TOTP, recuperación, sesiones). Independiente de Keycloak.
-- Nunca se guardan contraseñas, secretos TOTP ni tokens en claro: bcrypt, AES-GCM y SHA-256 respectivamente.
CREATE SCHEMA adminauth;

CREATE TABLE adminauth.admin_user (
    id                  uuid        PRIMARY KEY,
    email               text        NOT NULL,
    display_name        text        NOT NULL,
    password_hash       text,                                  -- NULL = invitado que aún no definió contraseña
    enabled             boolean     NOT NULL DEFAULT true,
    roles               text[]      NOT NULL,
    mfa_secret_enc      text,
    mfa_confirmed_at    timestamptz,
    mfa_last_step       bigint,                                -- anti-replay del código TOTP
    failed_attempts     integer     NOT NULL DEFAULT 0,
    locked_until        timestamptz,
    password_changed_at timestamptz,
    last_login_at       timestamptz,
    created_at          timestamptz NOT NULL,
    updated_at          timestamptz NOT NULL,
    CONSTRAINT admin_roles_valid CHECK (cardinality(roles) >= 1 AND roles <@ ARRAY['platform-admin','platform-billing','platform-support']),
    CONSTRAINT admin_email_fmt CHECK (email = lower(email) AND email ~ '^[^@\s]+@[^@\s]+$' AND char_length(email) <= 254)
);
CREATE UNIQUE INDEX admin_user_email_uq ON adminauth.admin_user (email);

CREATE TABLE adminauth.session (
    id                    uuid        PRIMARY KEY,
    user_id               uuid        NOT NULL REFERENCES adminauth.admin_user (id),
    refresh_hash          text        NOT NULL,
    previous_refresh_hash text,                                -- detecta reutilización de un refresh ya rotado
    ip                    text,
    user_agent            text,
    created_at            timestamptz NOT NULL,
    last_used_at          timestamptz NOT NULL,
    expires_at            timestamptz NOT NULL,
    revoked_at            timestamptz,
    revoked_reason        text
);
CREATE UNIQUE INDEX admin_session_refresh_uq ON adminauth.session (refresh_hash);
CREATE INDEX admin_session_user_idx ON adminauth.session (user_id) WHERE revoked_at IS NULL;

CREATE TABLE adminauth.one_time_token (
    id          uuid        PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES adminauth.admin_user (id),
    purpose     text        NOT NULL,
    token_hash  text        NOT NULL,
    expires_at  timestamptz NOT NULL,
    used_at     timestamptz,
    created_at  timestamptz NOT NULL,
    CONSTRAINT ott_purpose CHECK (purpose IN ('RESET_PASSWORD','INVITE','MFA_CHALLENGE'))
);
CREATE UNIQUE INDEX ott_hash_uq ON adminauth.one_time_token (token_hash);

CREATE TABLE adminauth.recovery_code (
    id         uuid        PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES adminauth.admin_user (id),
    code_hash  text        NOT NULL,
    used_at    timestamptz
);
CREATE UNIQUE INDEX recovery_code_uq ON adminauth.recovery_code (user_id, code_hash);
