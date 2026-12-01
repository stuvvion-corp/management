-- Impersonación controlada: el token opaco NUNCA se guarda (solo su SHA-256). Una sesión activa por administrador. Máx. 30 minutos.
CREATE SCHEMA impersonation;

CREATE TABLE impersonation.session (
    id              uuid        PRIMARY KEY,
    actor_id        text        NOT NULL,                 -- administrador real
    target_user_id  text        NOT NULL,                 -- usuario efectivo (identidad del tenant)
    organization_id uuid        NOT NULL,
    app_key         text        NOT NULL,
    reason          text        NOT NULL,
    status          text        NOT NULL,
    token_hash      text        NOT NULL,
    device_info     text,
    approval_id     uuid,
    started_at      timestamptz NOT NULL,
    expires_at      timestamptz NOT NULL,
    ended_at        timestamptz,
    ended_by        text,
    CONSTRAINT imp_status CHECK (status IN ('ACTIVE','ENDED','EXPIRED','REVOKED')),
    CONSTRAINT imp_reason CHECK (char_length(reason) BETWEEN 10 AND 500),
    CONSTRAINT imp_app_key CHECK (app_key ~ '^[a-z][a-z0-9-]{1,39}$'),
    CONSTRAINT imp_max_duration CHECK (expires_at > started_at AND expires_at <= started_at + interval '30 minutes'),
    CONSTRAINT imp_not_self CHECK (target_user_id <> actor_id)
);
CREATE UNIQUE INDEX imp_one_active_per_actor ON impersonation.session (actor_id) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX imp_token_hash_uq ON impersonation.session (token_hash);
CREATE INDEX imp_list_idx ON impersonation.session (started_at DESC, id DESC);
CREATE INDEX imp_org_idx ON impersonation.session (organization_id, started_at DESC);
CREATE INDEX imp_expiry_idx ON impersonation.session (expires_at) WHERE status = 'ACTIVE';
