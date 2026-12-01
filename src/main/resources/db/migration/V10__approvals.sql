-- Aprobaciones (principio de cuatro ojos) para operaciones sensibles. El aprobador DEBE ser distinto del solicitante (también por CHECK).
CREATE SCHEMA approvals;

CREATE TABLE approvals.approval_request (
    id              uuid        PRIMARY KEY,
    action          text        NOT NULL,
    target_type     text        NOT NULL,
    target_id       text        NOT NULL,                 -- "*" si la operación no apunta a un recurso concreto
    organization_id uuid,
    requested_by    text        NOT NULL,
    reason          text        NOT NULL,
    status          text        NOT NULL,
    decided_by      text,
    decided_at      timestamptz,
    decision_note   text,
    expires_at      timestamptz NOT NULL,
    consumed_at     timestamptz,
    created_at      timestamptz NOT NULL,
    updated_at      timestamptz NOT NULL,
    version         bigint      NOT NULL DEFAULT 0,
    CONSTRAINT approval_status CHECK (status IN ('PENDING','APPROVED','REJECTED','EXPIRED','CANCELED','CONSUMED')),
    CONSTRAINT approval_action CHECK (action ~ '^[a-z][a-z0-9_.:-]{2,99}$'),
    CONSTRAINT approval_reason CHECK (char_length(reason) BETWEEN 10 AND 500),
    CONSTRAINT approval_four_eyes CHECK (decided_by IS NULL OR status IN ('CANCELED','EXPIRED','CONSUMED') OR decided_by <> requested_by),
    CONSTRAINT approval_decided CHECK (status = 'PENDING' OR status = 'EXPIRED' OR decided_by IS NOT NULL)
);
CREATE INDEX approval_list_idx ON approvals.approval_request (status, created_at DESC, id DESC);
CREATE INDEX approval_created_idx ON approvals.approval_request (created_at DESC, id DESC);
CREATE INDEX approval_expiry_idx ON approvals.approval_request (expires_at) WHERE status IN ('PENDING','APPROVED');
