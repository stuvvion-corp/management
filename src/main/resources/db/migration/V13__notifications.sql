-- Notificaciones push. Solo contenido GENÉRICO (sin datos sensibles); el detalle se consulta autenticado en la app.
CREATE SCHEMA notifications;

CREATE TABLE notifications.device (
    id            uuid        PRIMARY KEY,
    user_id       text        NOT NULL,
    platform      text        NOT NULL,
    token         text        NOT NULL,                 -- token FCM; dato operativo sensible: no se registra en logs ni se devuelve completo
    label         text,
    min_severity  smallint    NOT NULL DEFAULT 2,       -- recibe incidentes con severidad numérica <= min_severity (1 = SEV1)
    enabled       boolean     NOT NULL DEFAULT true,
    created_at    timestamptz NOT NULL,
    updated_at    timestamptz NOT NULL,
    last_seen_at  timestamptz NOT NULL,
    CONSTRAINT device_platform CHECK (platform IN ('IOS','ANDROID','WEB')),
    CONSTRAINT device_min_severity CHECK (min_severity BETWEEN 1 AND 4)
);
CREATE UNIQUE INDEX device_token_uq ON notifications.device (token);
CREATE INDEX device_user_idx ON notifications.device (user_id);
CREATE INDEX device_fanout_idx ON notifications.device (min_severity) WHERE enabled;

-- Outbox: el envío es asíncrono, con reintentos y arrendamiento (SKIP LOCKED) para que varias réplicas no dupliquen envíos.
CREATE TABLE notifications.outbox (
    id               uuid        PRIMARY KEY,
    device_id        uuid        NOT NULL REFERENCES notifications.device (id) ON DELETE CASCADE,
    title            text        NOT NULL,
    body             text        NOT NULL,
    data             jsonb       NOT NULL DEFAULT '{}'::jsonb,
    severity         smallint    NOT NULL,
    status           text        NOT NULL,
    attempts         integer     NOT NULL DEFAULT 0,
    next_attempt_at  timestamptz NOT NULL,
    last_error       text,
    created_at       timestamptz NOT NULL,
    sent_at          timestamptz,
    CONSTRAINT outbox_status CHECK (status IN ('PENDING','SENDING','SENT','DEAD'))
);
CREATE INDEX outbox_due_idx ON notifications.outbox (next_attempt_at) WHERE status IN ('PENDING','SENDING');
CREATE INDEX outbox_purge_idx ON notifications.outbox (created_at) WHERE status IN ('SENT','DEAD');
