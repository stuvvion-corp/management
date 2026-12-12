-- Credentials area of Manager: integration settings and secrets (e.g. the Resend API key) managed by platform administrators,
-- with an immutable change history. The `.env` only bootstraps these values.
-- Secret values are AES-256-GCM ciphertext (key outside the database); `hint` keeps at most the last 4 characters.
CREATE SCHEMA credentials;

CREATE TABLE credentials.credential (
    key         text        PRIMARY KEY,
    secret      boolean     NOT NULL,
    value       text        NOT NULL,           -- ciphertext when secret, plain value otherwise
    key_id      text,                           -- id of the encryption key (rotation)
    hint        text,
    version     bigint      NOT NULL,
    updated_by  text        NOT NULL,
    updated_at  timestamptz NOT NULL,
    CONSTRAINT credential_key_fmt CHECK (key ~ '^[a-z0-9][a-z0-9._-]{1,99}$'),
    CONSTRAINT credential_secret_encrypted CHECK (NOT secret OR key_id IS NOT NULL),
    CONSTRAINT credential_hint_short CHECK (hint IS NULL OR length(hint) <= 4),
    CONSTRAINT credential_version_positive CHECK (version > 0)
);

-- Append-only history: who changed what, when and why. Never holds secret values.
CREATE TABLE credentials.credential_change (
    id              uuid        PRIMARY KEY,
    key             text        NOT NULL,
    action          text        NOT NULL,
    version         bigint      NOT NULL,
    actor_id        text        NOT NULL,
    reason          text        NOT NULL,
    hint            text,
    value_preview   text,                       -- new value of NON-secret settings only
    correlation_id  text,
    occurred_at     timestamptz NOT NULL,
    CONSTRAINT credential_change_action_valid CHECK (action IN ('SET', 'CLEAR')),
    CONSTRAINT credential_change_reason_len CHECK (length(reason) BETWEEN 3 AND 500),
    CONSTRAINT credential_change_hint_short CHECK (hint IS NULL OR length(hint) <= 4)
);
CREATE INDEX credential_change_time_idx ON credentials.credential_change (occurred_at DESC, id DESC);
CREATE INDEX credential_change_key_time_idx ON credentials.credential_change (key, occurred_at DESC, id DESC);

-- Defence in depth on top of the grants: the history cannot be rewritten, not even by the owner role.
CREATE FUNCTION credentials.reject_history_rewrite() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'credentials.credential_change is append-only';
END
$$;
CREATE TRIGGER credential_change_append_only
    BEFORE UPDATE OR DELETE ON credentials.credential_change
    FOR EACH ROW EXECUTE FUNCTION credentials.reject_history_rewrite();
CREATE TRIGGER credential_change_no_truncate
    BEFORE TRUNCATE ON credentials.credential_change
    FOR EACH STATEMENT EXECUTE FUNCTION credentials.reject_history_rewrite();
