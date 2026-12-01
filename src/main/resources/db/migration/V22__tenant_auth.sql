-- Autenticación de CLIENTES (usuarios de cada organización/tenant que contrata los servicios). Contexto `tenantauth`.
-- Es independiente de `adminauth` (administradores de STUVVION) y de Keycloak (apps y cuentas de servicio).
-- Nunca se guardan contraseñas ni tokens en claro: bcrypt y SHA-256. Sin FK entre esquemas (cada contexto valida por su API).
CREATE SCHEMA tenantauth;

CREATE TABLE tenantauth.tenant_user (
    id                  uuid        PRIMARY KEY,
    organization_id     uuid        NOT NULL,
    email               text        NOT NULL,
    display_name        text        NOT NULL,
    password_hash       text,                                  -- NULL = invitado que aún no definió contraseña
    role                text        NOT NULL,
    enabled             boolean     NOT NULL DEFAULT true,
    email_verified_at   timestamptz,
    terms_accepted_at   timestamptz,
    failed_attempts     integer     NOT NULL DEFAULT 0,
    locked_until        timestamptz,
    password_changed_at timestamptz,
    last_login_at       timestamptz,
    created_at          timestamptz NOT NULL,
    updated_at          timestamptz NOT NULL,
    CONSTRAINT tenant_user_role      CHECK (role IN ('OWNER', 'MEMBER')),
    CONSTRAINT tenant_user_email_fmt CHECK (email = lower(email) AND email ~ '^[^@\s]+@[^@\s]+$' AND char_length(email) <= 254),
    CONSTRAINT tenant_user_name_len  CHECK (char_length(display_name) BETWEEN 1 AND 120)
);
CREATE UNIQUE INDEX tenant_user_email_uq ON tenantauth.tenant_user (email);
CREATE INDEX tenant_user_org_idx ON tenantauth.tenant_user (organization_id, created_at, id);

CREATE TABLE tenantauth.session (
    id                    uuid        PRIMARY KEY,
    user_id               uuid        NOT NULL REFERENCES tenantauth.tenant_user (id),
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
CREATE UNIQUE INDEX tenant_session_refresh_uq ON tenantauth.session (refresh_hash);
CREATE INDEX tenant_session_prev_idx ON tenantauth.session (previous_refresh_hash) WHERE previous_refresh_hash IS NOT NULL;
CREATE INDEX tenant_session_user_idx ON tenantauth.session (user_id) WHERE revoked_at IS NULL;

-- Tokens de un solo uso. APP_LAUNCH = código SSO de 60 s para abrir una app (CMS, Ecommerce…); `app_key` es obligatorio solo en ese caso.
CREATE TABLE tenantauth.one_time_token (
    id          uuid        PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES tenantauth.tenant_user (id),
    purpose     text        NOT NULL,
    app_key     text,
    token_hash  text        NOT NULL,
    expires_at  timestamptz NOT NULL,
    used_at     timestamptz,
    created_at  timestamptz NOT NULL,
    CONSTRAINT tenant_ott_purpose CHECK (purpose IN ('VERIFY_EMAIL', 'RESET_PASSWORD', 'INVITE', 'APP_LAUNCH')),
    CONSTRAINT tenant_ott_app_key CHECK ((purpose = 'APP_LAUNCH') = (app_key IS NOT NULL)),
    CONSTRAINT tenant_ott_app_key_fmt CHECK (app_key IS NULL OR app_key ~ '^[a-z][a-z0-9-]{1,39}$')
);
CREATE UNIQUE INDEX tenant_ott_hash_uq ON tenantauth.one_time_token (token_hash);
CREATE INDEX tenant_ott_user_idx ON tenantauth.one_time_token (user_id, purpose);
