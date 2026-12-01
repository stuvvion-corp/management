-- Consumption measurement. `metering` schema (avoiding the term "usage," as it is a reserved keyword in GRANT statements).
-- Events are APPEND-ONLY (enforced via triggers and permissions): a correction is handled as a compensating event, never as an UPDATE.
CREATE SCHEMA metering;

-- Closed catalog of billable/measureable metrics; managed by migration.
CREATE TABLE metering.metric (
    key              text        PRIMARY KEY,
    unit             text        NOT NULL,
    entitlement_key  text,
    description      text        NOT NULL,
    status           text        NOT NULL DEFAULT 'ACTIVE',
    created_at       timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT metric_key_format CHECK (key ~ '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$' AND char_length(key) <= 100),
    CONSTRAINT metric_unit_format CHECK (unit ~ '^[a-z][a-z0-9_]{0,19}$'),
    CONSTRAINT metric_status_enum CHECK (status IN ('ACTIVE', 'RETIRED'))
);

INSERT INTO metering.metric (key, unit, entitlement_key, description) VALUES
    ('api.requests',     'request', 'api.requests.monthly', 'API Requests'),
    ('storage.gb_hours', 'gb_hour', NULL,                   'GB-hours of storage');

-- Consumption event. Idempotency: PK (app_key, event_id); a retry does not perform an insertion (ON CONFLICT DO NOTHING).
CREATE TABLE metering.usage_event (
    app_key          text          NOT NULL,
    event_id         text          NOT NULL,
    organization_id  uuid          NOT NULL,
    metric           text          NOT NULL REFERENCES metering.metric (key),
    kind             text          NOT NULL,
    quantity         numeric(20,6) NOT NULL,
    unit             text          NOT NULL,
    occurred_at      timestamptz   NOT NULL,
    period           text          NOT NULL,                  -- 'YYYY-MM' (UTC calendar month of occurred_at)
    corrects_event_id text,
    correlation_id   text,
    schema_version   integer       NOT NULL,
    received_at      timestamptz   NOT NULL,
    recorded_by      text          NOT NULL,                  -- authenticated service account
    PRIMARY KEY (app_key, event_id),
    CONSTRAINT usage_event_id_format CHECK (event_id ~ '^[A-Za-z0-9._:-]{1,100}$'),
    CONSTRAINT usage_event_kind_enum CHECK (kind IN ('USAGE', 'CORRECTION')),
    CONSTRAINT usage_event_period_fmt CHECK (period ~ '^[0-9]{4}-(0[1-9]|1[0-2])$'),
    CONSTRAINT usage_event_quantity_rule CHECK (
        (kind = 'USAGE' AND quantity > 0 AND corrects_event_id IS NULL) OR
        (kind = 'CORRECTION' AND quantity <> 0 AND corrects_event_id IS NOT NULL))
);

-- Reconciliation (sum of events per period) and readings per period.
CREATE INDEX usage_event_period_idx ON metering.usage_event (period, organization_id, app_key, metric);

CREATE FUNCTION metering.forbid_usage_event_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'usage_event is append-only';
END
$$;
CREATE TRIGGER usage_event_append_only BEFORE UPDATE OR DELETE ON metering.usage_event
    FOR EACH ROW EXECUTE FUNCTION metering.forbid_usage_event_change();
CREATE TRIGGER usage_event_no_truncate BEFORE TRUNCATE ON metering.usage_event
    FOR EACH STATEMENT EXECUTE FUNCTION metering.forbid_usage_event_change();

-- Monthly aggregate maintained via an atomic upsert within the same transaction as the event.
-- The primary key (PK) also serves as the index for reads (org, app, period).
CREATE TABLE metering.usage_aggregate (
    organization_id uuid          NOT NULL,
    app_key         text          NOT NULL,
    period          text          NOT NULL,
    metric          text          NOT NULL REFERENCES metering.metric (key),
    quantity        numeric(20,6) NOT NULL,
    event_count     bigint        NOT NULL,
    updated_at      timestamptz   NOT NULL,
    PRIMARY KEY (organization_id, app_key, period, metric)
);

-- Period closed for invoicing: no longer accepts events (adjustments are handled as corrections in the open period).
CREATE TABLE metering.period_close (
    organization_id uuid        NOT NULL,
    app_key         text        NOT NULL,
    period          text        NOT NULL,
    closed_by       text        NOT NULL,
    closed_at       timestamptz NOT NULL,
    PRIMARY KEY (organization_id, app_key, period)
);