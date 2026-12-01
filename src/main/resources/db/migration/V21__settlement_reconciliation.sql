-- Conciliación contra extractos de liquidación: se guarda la corrida y sus discrepancias, no el extracto completo (minimización).
CREATE TABLE payments.settlement_run (
    id           uuid        PRIMARY KEY,
    provider     text        NOT NULL,
    period_from  timestamptz NOT NULL,
    period_to    timestamptz NOT NULL,
    uploaded_by  text        NOT NULL,
    uploaded_at  timestamptz NOT NULL,
    lines_count  integer     NOT NULL,
    matched_count integer    NOT NULL,
    CONSTRAINT sr_provider CHECK (provider IN ('STRIPE','NUVEI')),
    CONSTRAINT sr_period CHECK (period_to > period_from)
);
CREATE INDEX settlement_run_idx ON payments.settlement_run (uploaded_at DESC, id DESC);

CREATE TABLE payments.settlement_finding (
    id                 uuid   PRIMARY KEY,
    run_id             uuid   NOT NULL REFERENCES payments.settlement_run (id),
    kind               text   NOT NULL,
    provider_reference text,
    payment_id         uuid,
    expected_minor     bigint,
    actual_minor       bigint,
    currency           text,
    CONSTRAINT sf_kind CHECK (kind IN ('UNKNOWN_PAYMENT','MISSING_IN_SETTLEMENT','AMOUNT_MISMATCH','CURRENCY_MISMATCH','DUPLICATE_LINE'))
);
CREATE INDEX settlement_finding_run ON payments.settlement_finding (run_id);
