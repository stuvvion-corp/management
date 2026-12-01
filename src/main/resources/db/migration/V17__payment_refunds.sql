-- Reembolsos de cobros en línea. Solo se agregan/actualizan filas (sin DELETE). La suma de reembolsos no fallidos nunca supera lo cobrado
-- (se comprueba en la aplicación con el cobro bloqueado FOR UPDATE; el índice único protege la idempotencia).
CREATE TABLE payments.refund (
    id                 uuid        PRIMARY KEY,
    payment_id         uuid        NOT NULL REFERENCES payments.payment (id),
    organization_id    uuid        NOT NULL,
    amount_minor       bigint      NOT NULL,
    currency           text        NOT NULL,
    reason             text        NOT NULL,
    status             text        NOT NULL,
    request_key        text        NOT NULL,
    provider_refund_id text,
    failure_reason     text,
    requested_by       text        NOT NULL,
    approval_id        uuid,
    created_at         timestamptz NOT NULL,
    updated_at         timestamptz NOT NULL,
    version            bigint      NOT NULL DEFAULT 0,
    CONSTRAINT refund_status CHECK (status IN ('PENDING','SUCCEEDED','FAILED','MANUAL_REQUIRED')),
    CONSTRAINT refund_amount CHECK (amount_minor > 0),
    CONSTRAINT refund_currency CHECK (currency ~ '^[A-Z]{3}$')
);
CREATE UNIQUE INDEX refund_request_key ON payments.refund (payment_id, request_key);
CREATE UNIQUE INDEX refund_provider_id ON payments.refund (provider_refund_id) WHERE provider_refund_id IS NOT NULL;
CREATE INDEX refund_payment ON payments.refund (payment_id, created_at);
CREATE INDEX refund_pending ON payments.refund (created_at) WHERE status = 'PENDING' AND provider_refund_id IS NOT NULL;
CREATE INDEX payment_stale_pending ON payments.payment (created_at) WHERE status = 'PENDING';
