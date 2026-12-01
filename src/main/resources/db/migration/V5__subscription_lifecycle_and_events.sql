-- Subscription lifecycle (trial, cancellation at the end of the period, scheduled plan change)
-- and an append-only history of changes. Additive to V4: it does not modify any existing columns.

ALTER TABLE entitlements.subscription
    ADD COLUMN trial_end               timestamptz,
    ADD COLUMN cancel_at_period_end    boolean     NOT NULL DEFAULT false,
    ADD COLUMN pending_plan_version_id uuid;       -- scheduled plan change at the end of the period (no FK between schemas)

ALTER TABLE entitlements.subscription
    ADD CONSTRAINT subscription_trial_after_start  CHECK (trial_end IS NULL OR trial_end > period_start),
    ADD CONSTRAINT subscription_canceled_is_final  CHECK (status <> 'CANCELED' OR (cancel_at_period_end = false AND pending_plan_version_id IS NULL));

-- List of a customer's subscriptions (includes cancelled ones; the partial index in V4 does not cover these).
CREATE INDEX subscription_org_idx ON entitlements.subscription (organization_id, created_at DESC, id DESC);

-- ---------------------------------------------------------------------------
-- entitlements.subscription event: history of every change (who, when, from what to what). Append-only.
-- ---------------------------------------------------------------------------
CREATE TABLE entitlements.subscription_event (
    id                    uuid        PRIMARY KEY,                       -- UUIDv7
    subscription_id       uuid        NOT NULL REFERENCES entitlements.subscription (id),
    organization_id       uuid        NOT NULL,                          -- denormalized: timeline per customer without JOIN
    app_key               text        NOT NULL,
    occurred_at           timestamptz NOT NULL,
    actor_id              text        NOT NULL,
    event_type            text        NOT NULL,
    from_status           text,
    to_status             text        NOT NULL,
    from_plan_version_id  uuid,
    to_plan_version_id    uuid        NOT NULL,
    reason                text,
    correlation_id        text,
    CONSTRAINT subscription_event_type_enum CHECK (event_type IN ('ASSIGNED', 'PLAN_CHANGED', 'PLAN_CHANGE_SCHEDULED', 'CANCEL_SCHEDULED', 'CANCELED', 'SUSPENDED', 'REACTIVATED')),
    CONSTRAINT subscription_event_to_status   CHECK (to_status   IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'SUSPENDED', 'CANCELED')),
    CONSTRAINT subscription_event_from_status CHECK (from_status IS NULL OR from_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'SUSPENDED', 'CANCELED')),
    CONSTRAINT subscription_event_reason_len  CHECK (reason IS NULL OR char_length(reason) <= 500)
);

-- History of a subscription (most recent first, keyset).
CREATE INDEX subscription_event_sub_idx ON entitlements.subscription_event (subscription_id, occurred_at DESC, id DESC);
-- Customer timeline (support, audit).
CREATE INDEX subscription_event_org_idx ON entitlements.subscription_event (organization_id, occurred_at DESC, id DESC);

CREATE FUNCTION entitlements.reject_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'entitlements.subscription_event is append-only (% not allowed)', TG_OP USING ERRCODE = '42501';
END $$;

CREATE TRIGGER subscription_event_append_only
    BEFORE UPDATE OR DELETE ON entitlements.subscription_event
    FOR EACH ROW EXECUTE FUNCTION entitlements.reject_mutation();