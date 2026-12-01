-- Service accounts for first-party apps (StuvGraph CMS, StuvCommerce, usage writers). OAuth2 client_credentials issued by
-- Management itself: no third-party identity provider is involved. Secrets are random 256-bit values stored as SHA-256 digests.
CREATE SCHEMA serviceauth;

CREATE TABLE serviceauth.service_account (
    id                    uuid        PRIMARY KEY,
    client_id             text        NOT NULL,
    description           text        NOT NULL DEFAULT '',
    secret_hash           text        NOT NULL,
    previous_secret_hash  text,                       -- kept during a rotation grace period
    previous_valid_until  timestamptz,
    scopes                text[]      NOT NULL,
    app_key               text,                       -- optional app the account represents (claim `app_key`)
    enabled               boolean     NOT NULL DEFAULT true,
    failed_attempts       integer     NOT NULL DEFAULT 0,
    locked_until          timestamptz,
    last_used_at          timestamptz,
    rotated_at            timestamptz,
    created_at            timestamptz NOT NULL,
    updated_at            timestamptz NOT NULL,
    CONSTRAINT service_account_client_fmt CHECK (client_id ~ '^[a-z0-9][a-z0-9._-]{2,62}$'),
    CONSTRAINT service_account_scopes_nonempty CHECK (cardinality(scopes) > 0)
);
CREATE UNIQUE INDEX service_account_client_uq ON serviceauth.service_account (client_id);
