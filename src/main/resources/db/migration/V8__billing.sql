-- Invoicing. Amounts must ALWAYS be in minor units (bigint) + ISO 4217 currency code. No `double` types.
CREATE SCHEMA billing;

-- Rate by metric and plan version: price_minor for every `per_units` units of overage.
CREATE TABLE billing.rate (
    id               uuid        PRIMARY KEY,
    plan_version_id  uuid        NOT NULL,                    -- plans.plan_version (no FK across schemas; validated via API)
    metric           text        NOT NULL,
    currency         text        NOT NULL,
    price_minor      bigint      NOT NULL,
    per_units        bigint      NOT NULL DEFAULT 1,
    created_by       text        NOT NULL,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    CONSTRAINT rate_currency CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT rate_price CHECK (price_minor >= 0),
    CONSTRAINT rate_per_units CHECK (per_units >= 1),
    CONSTRAINT rate_version_metric_uq UNIQUE (plan_version_id, metric)   -- it is also the rate search index
);

-- An invoice for (organization, application, period): the UNIQUE constraint makes the period closing idempotent.
CREATE TABLE billing.invoice (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL,
    app_key          text        NOT NULL,
    period           text        NOT NULL,
    subscription_id  uuid        NOT NULL,
    plan_version_id  uuid        NOT NULL,
    status           text        NOT NULL,
    currency         text        NOT NULL,
    total_minor      bigint      NOT NULL,
    void_reason      text,
    created_by       text        NOT NULL,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    issued_at        timestamptz,
    paid_at          timestamptz,
    voided_at        timestamptz,
    version          bigint      NOT NULL DEFAULT 0,
    CONSTRAINT invoice_status_enum CHECK (status IN ('DRAFT', 'ISSUED', 'PAID', 'VOID')),
    CONSTRAINT invoice_period_fmt  CHECK (period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT invoice_currency    CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT invoice_total       CHECK (total_minor >= 0),
    CONSTRAINT invoice_void_reason CHECK (status <> 'VOID' OR void_reason IS NOT NULL),
    CONSTRAINT invoice_org_app_period_uq UNIQUE (organization_id, app_key, period)
);
-- Keyset listing by organization (without OFFSET).
CREATE INDEX invoice_org_keyset_idx ON billing.invoice (organization_id, created_at DESC, id DESC);

CREATE TABLE billing.invoice_line (
    id               uuid          PRIMARY KEY,
    invoice_id       uuid          NOT NULL REFERENCES billing.invoice (id),
    line_no          integer       NOT NULL,
    kind             text          NOT NULL,
    metric           text,
    description      text          NOT NULL,
    quantity         numeric(20,6) NOT NULL,
    unit_price_minor bigint        NOT NULL,
    amount_minor     bigint        NOT NULL,
    CONSTRAINT invoice_line_kind CHECK (kind IN ('RECURRING', 'OVERAGE')),
    CONSTRAINT invoice_line_amount CHECK (amount_minor >= 0 AND unit_price_minor >= 0),
    CONSTRAINT invoice_line_no_uq UNIQUE (invoice_id, line_no)            -- index for reading lines by invoice
);

-- Transitions (defense in depth; the domain already validates them).
CREATE FUNCTION billing.guard_invoice() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status = NEW.status THEN
        IF OLD.status <> 'DRAFT' AND (NEW.total_minor <> OLD.total_minor OR NEW.currency <> OLD.currency) THEN
            RAISE EXCEPTION 'invoice amounts are frozen once issued';
END IF;
RETURN NEW;
END IF;
    IF NOT ((OLD.status = 'DRAFT'  AND NEW.status IN ('ISSUED', 'VOID')) OR
            (OLD.status = 'ISSUED' AND NEW.status IN ('PAID', 'VOID'))) THEN
        RAISE EXCEPTION 'illegal invoice transition % -> %', OLD.status, NEW.status;
END IF;
RETURN NEW;
END
$$;
CREATE TRIGGER invoice_guard BEFORE UPDATE ON billing.invoice FOR EACH ROW EXECUTE FUNCTION billing.guard_invoice();

-- Lines are only inserted while the invoice is in draft status and are never modified.
CREATE FUNCTION billing.guard_invoice_line() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN
        RAISE EXCEPTION 'invoice lines are immutable';
END IF;
    IF (SELECT status FROM billing.invoice WHERE id = NEW.invoice_id) <> 'DRAFT' THEN
        RAISE EXCEPTION 'lines can only be added to a DRAFT invoice';
END IF;
RETURN NEW;
END
$$;
CREATE TRIGGER invoice_line_guard BEFORE INSERT OR UPDATE OR DELETE ON billing.invoice_line
    FOR EACH ROW EXECUTE FUNCTION billing.guard_invoice_line();