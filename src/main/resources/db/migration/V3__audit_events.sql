-- Security audit: inserts only, partitioned by month (retention = partition DROP).
CREATE TABLE audit.audit_event (
    id               uuid        NOT NULL,
    occurred_at      timestamptz NOT NULL,
    actor_id         text        NOT NULL,
    actor_type       text        NOT NULL,
    action           text        NOT NULL,
    target_type      text        NOT NULL,
    target_id        text,
    organization_id  uuid,
    outcome          text        NOT NULL,
    correlation_id   text,
    metadata         jsonb       NOT NULL DEFAULT '{}'::jsonb,
    PRIMARY KEY (id, occurred_at),
    CONSTRAINT audit_actor_type_enum CHECK (actor_type IN ('PLATFORM_USER', 'SERVICE', 'SYSTEM')),
    CONSTRAINT audit_outcome_enum    CHECK (outcome IN ('SUCCESS', 'DENIED', 'FAILURE')),
    CONSTRAINT audit_action_len      CHECK (char_length(action) BETWEEN 1 AND 100)
) PARTITION BY RANGE (occurred_at);

CREATE INDEX audit_event_org_time_idx    ON audit.audit_event (organization_id, occurred_at DESC, id DESC);
CREATE INDEX audit_event_time_idx        ON audit.audit_event (occurred_at DESC, id DESC);
CREATE INDEX audit_event_action_time_idx ON audit.audit_event (action, occurred_at DESC, id DESC);

CREATE FUNCTION audit.reject_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit.audit_event is append-only (% not allowed)', TG_OP USING ERRCODE = '42501';
END $$;

CREATE TRIGGER audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit.audit_event
    FOR EACH ROW EXECUTE FUNCTION audit.reject_mutation();

CREATE FUNCTION audit.ensure_month_partition(month_start date) RETURNS void LANGUAGE plpgsql AS $$
DECLARE
part_name text := format('audit_event_%s', to_char(month_start, 'YYYY_MM'));
BEGIN
EXECUTE format(
    'CREATE TABLE IF NOT EXISTS audit.%I PARTITION OF audit.audit_event FOR VALUES FROM (%L) TO (%L)',
    part_name, month_start, (month_start + interval '1 month')::date);
END $$;

CREATE TABLE audit.audit_event_default PARTITION OF audit.audit_event DEFAULT;

-- Previous month + the next 12. A monthly job should call `ensure_month_partition()` for the upcoming months.
DO $$
DECLARE m date := (date_trunc('month', now()) - interval '1 month')::date;
BEGIN
FOR i IN 0..13 LOOP
        PERFORM audit.ensure_month_partition((m + (i || ' month')::interval)::date);
END LOOP;
END $$;