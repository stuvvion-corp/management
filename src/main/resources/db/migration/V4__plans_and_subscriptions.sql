-- New contexts: plans (versioned plans + catalog of entitlement keys) and
-- entitlements (subscriptions). No foreign keys BETWEEN schemas: each context validates the others
-- by their public API when writing; no table is deleted (no DELETE for the runtime role), so there are no orphans.
-- Requires PostgreSQL 15+ (NULLS NOT DISTINCT).
CREATE SCHEMA plans;
CREATE SCHEMA entitlements;

-- ---------------------------------------------------------------------------
-- plans.entitlement definition: a fixed catalog of valid keys (managed via migration).
-- ---------------------------------------------------------------------------
CREATE TABLE plans.entitlement_definition (
    key          text        PRIMARY KEY,
    value_type   text        NOT NULL,
    description  text        NOT NULL,
    status       text        NOT NULL DEFAULT 'ACTIVE',
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT entitlement_key_format CHECK (key ~ '^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$' AND char_length(key) <= 100),
    CONSTRAINT entitlement_type_enum  CHECK (value_type IN ('INT_LIMIT', 'BOOLEAN', 'QUOTA_PERIOD')),
    CONSTRAINT entitlement_status_enum CHECK (status IN ('ACTIVE', 'RETIRED')),
    -- Allows a composite FK (key, value_type): the value type cannot contradict the definition.
    CONSTRAINT entitlement_key_type_uq UNIQUE (key, value_type)
);

INSERT INTO plans.entitlement_definition (key, value_type, description) VALUES
    ('cms.content_types.max',               'INT_LIMIT',    'Maximum number of content types'),
    ('cms.entries.max',                     'INT_LIMIT',    'Maximum number of content entries'),
    ('cms.locales.max',                     'INT_LIMIT',    'Maximum number of locales'),
    ('ecommerce.products.max',              'INT_LIMIT',    'Maximum number of products'),
    ('api.requests.monthly',                'QUOTA_PERIOD', 'API requests per billing period'),
    ('storage.gb',                          'INT_LIMIT',    'Storage in GB'),
    ('integrations.integration_key.enabled','BOOLEAN',      'Integration via API key enabled');

-- ---------------------------------------------------------------------------
-- plans.plan: stable identity (app + key) and visibility. Immutable, except for name/updated_at.
-- ---------------------------------------------------------------------------
CREATE TABLE plans.plan (
    id               uuid        PRIMARY KEY,                  -- UUIDv7: not usefully enumerable
    app_key          text        NOT NULL,                     -- catalog.application key (validated via API, no FK)
    plan_key         text        NOT NULL,
    name             text        NOT NULL,
    visibility       text        NOT NULL,
    organization_id  uuid,
    created_by       text        NOT NULL,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    CONSTRAINT plan_app_key_format  CHECK (app_key ~ '^[a-z][a-z0-9-]{1,39}$'),
    CONSTRAINT plan_key_format      CHECK (plan_key ~ '^[a-z][a-z0-9-]{1,39}$'),
    CONSTRAINT plan_name_len        CHECK (char_length(name) BETWEEN 1 AND 200),
    CONSTRAINT plan_visibility_enum CHECK (visibility IN ('PUBLIC', 'PRIVATE')),
    -- PRIVATE => exactly one organization; PUBLIC => none.
    CONSTRAINT plan_visibility_scope CHECK (
        (visibility = 'PUBLIC'  AND organization_id IS NULL) OR
        (visibility = 'PRIVATE' AND organization_id IS NOT NULL))
);

-- Unique key by application and scope (NULLS NOT DISTINCT: two public plans cannot share a key).
CREATE UNIQUE INDEX plan_key_scope_uq ON plans.plan (app_key, plan_key, organization_id) NULLS NOT DISTINCT;
-- List of platforms/tenants by application with keyset (created_at DESC, id DESC).
CREATE INDEX plan_app_keyset_idx ON plans.plan (app_key, created_at DESC, id DESC);
-- List of platforms without application filter.
CREATE INDEX plan_keyset_idx     ON plans.plan (created_at DESC, id DESC);
-- Private plans of an organization (branch `organization_id = :org` of the tenant visibility filter).
CREATE INDEX plan_org_idx        ON plans.plan (organization_id) WHERE organization_id IS NOT NULL;

CREATE FUNCTION plans.forbid_plan_identity_change() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.app_key IS DISTINCT FROM OLD.app_key
       OR NEW.plan_key IS DISTINCT FROM OLD.plan_key
       OR NEW.visibility IS DISTINCT FROM OLD.visibility
       OR NEW.organization_id IS DISTINCT FROM OLD.organization_id THEN
        RAISE EXCEPTION 'plan identity and visibility are immutable';
END IF;
RETURN NEW;
END $$;

CREATE TRIGGER plan_identity_immutable
    BEFORE UPDATE ON plans.plan
    FOR EACH ROW EXECUTE FUNCTION plans.forbid_plan_identity_change();

-- ---------------------------------------------------------------------------
-- plans.plan_version: the published version is IMMUTABLE (price, cycle, entitlements).
-- ---------------------------------------------------------------------------
CREATE TABLE plans.plan_version (
    id              uuid        PRIMARY KEY,
    plan_id         uuid        NOT NULL REFERENCES plans.plan (id),
    version_number  integer     NOT NULL,
    status          text        NOT NULL DEFAULT 'DRAFT',
    currency        text        NOT NULL,
    amount_minor    bigint      NOT NULL,                      -- smaller units (cents); no floating decimals
    charge_type     text        NOT NULL,
    period          text,
    created_by      text        NOT NULL,
    created_at      timestamptz NOT NULL,
    modified_by     text        NOT NULL,
    updated_at      timestamptz NOT NULL,
    approved_by     text,
    approved_at     timestamptz,
    published_at    timestamptz,
    retired_at      timestamptz,
    version         bigint      NOT NULL DEFAULT 0,            -- optimistic locking
    CONSTRAINT plan_version_number_pos  CHECK (version_number >= 1),
    CONSTRAINT plan_version_status_enum CHECK (status IN ('DRAFT', 'PUBLISHED', 'RETIRED')),
    CONSTRAINT plan_version_currency    CHECK (currency ~ '^[A-Z]{3}$'),
    CONSTRAINT plan_version_amount      CHECK (amount_minor >= 0),
    CONSTRAINT plan_version_charge_enum CHECK (charge_type IN ('RECURRING', 'ONE_TIME', 'USAGE')),
    CONSTRAINT plan_version_period_enum CHECK (period IS NULL OR period IN ('MONTH', 'YEAR')),
    CONSTRAINT plan_version_period_rule CHECK (
        (charge_type = 'ONE_TIME' AND period IS NULL) OR (charge_type <> 'ONE_TIME' AND period IS NOT NULL)),
    CONSTRAINT plan_version_published_needs_approval CHECK (
        status = 'DRAFT' OR (approved_by IS NOT NULL AND approved_at IS NOT NULL AND published_at IS NOT NULL)),
    CONSTRAINT plan_version_retired_needs_time CHECK (status <> 'RETIRED' OR retired_at IS NOT NULL),
    CONSTRAINT plan_version_number_uq UNIQUE (plan_id, version_number)   -- also serves as an index by plan
);

-- At most ONE published version per plan (the previous one moves to RETIRED when the new one is published).
-- Furthermore, it is the index for the JOIN "current version of each plan."
CREATE UNIQUE INDEX plan_version_one_published_uq ON plans.plan_version (plan_id) WHERE status = 'PUBLISHED';

CREATE FUNCTION plans.guard_plan_version() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'plan versions cannot be deleted';
END IF;

    IF OLD.status = 'DRAFT' THEN
        IF NEW.status NOT IN ('DRAFT', 'PUBLISHED') THEN
            RAISE EXCEPTION 'a draft can only stay draft or be published';
END IF;
RETURN NEW;
END IF;

-- PUBLISHED / RETIRED: frozen content; only the status (PUBLISHED -> RETIRED) and its audit trail are changed.
    IF NEW.plan_id <> OLD.plan_id
       OR NEW.version_number <> OLD.version_number
       OR NEW.currency <> OLD.currency
       OR NEW.amount_minor <> OLD.amount_minor
       OR NEW.charge_type <> OLD.charge_type
       OR NEW.period IS DISTINCT FROM OLD.period
       OR NEW.created_by <> OLD.created_by
       OR NEW.created_at <> OLD.created_at
       OR NEW.approved_by IS DISTINCT FROM OLD.approved_by
       OR NEW.approved_at IS DISTINCT FROM OLD.approved_at
       OR NEW.published_at IS DISTINCT FROM OLD.published_at THEN
        RAISE EXCEPTION 'published plan versions are immutable';
END IF;
    IF OLD.status = 'PUBLISHED' AND NEW.status NOT IN ('PUBLISHED', 'RETIRED') THEN
        RAISE EXCEPTION 'invalid plan version transition';
END IF;
    IF OLD.status = 'RETIRED' AND NEW.status <> 'RETIRED' THEN
        RAISE EXCEPTION 'a retired plan version cannot be reactivated';
END IF;
RETURN NEW;
END $$;

CREATE TRIGGER plan_version_guard
    BEFORE UPDATE OR DELETE ON plans.plan_version
    FOR EACH ROW EXECUTE FUNCTION plans.guard_plan_version();

-- ---------------------------------------------------------------------------
-- plans.plan_version_entitlement: one row per entitlement for each version.
-- ---------------------------------------------------------------------------
CREATE TABLE plans.plan_version_entitlement (
    plan_version_id  uuid    NOT NULL REFERENCES plans.plan_version (id),
    entitlement_key  text    NOT NULL,
    value_type       text    NOT NULL,
    int_value        bigint,
    bool_value       boolean,
    PRIMARY KEY (plan_version_id, entitlement_key),            -- readership index by version
    FOREIGN KEY (entitlement_key, value_type) REFERENCES plans.entitlement_definition (key, value_type),
    CONSTRAINT pve_value_matches_type CHECK (
        (value_type IN ('INT_LIMIT', 'QUOTA_PERIOD') AND int_value IS NOT NULL AND int_value >= 0 AND bool_value IS NULL) OR
        (value_type = 'BOOLEAN' AND bool_value IS NOT NULL AND int_value IS NULL))
);

CREATE FUNCTION plans.guard_version_entitlement() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
target uuid;
    parent_status text;
BEGIN
    IF TG_OP = 'DELETE' THEN target := OLD.plan_version_id; ELSE target := NEW.plan_version_id; END IF;
SELECT status INTO parent_status FROM plans.plan_version WHERE id = target;
IF parent_status IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'entitlements are frozen once a plan version is published';
END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
RETURN NEW;
END $$;

CREATE TRIGGER plan_version_entitlement_guard
    BEFORE INSERT OR UPDATE OR DELETE ON plans.plan_version_entitlement
    FOR EACH ROW EXECUTE FUNCTION plans.guard_version_entitlement();

-- ---------------------------------------------------------------------------
-- entitlements.subscription: the plan version each organization has for each application.
-- ---------------------------------------------------------------------------
CREATE TABLE entitlements.subscription (
    id               uuid        PRIMARY KEY,
    organization_id  uuid        NOT NULL,
    app_key          text        NOT NULL,
    plan_version_id  uuid        NOT NULL,
    status           text        NOT NULL,
    period_start     timestamptz NOT NULL,
    period_end       timestamptz,
    created_by       text        NOT NULL,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    version          bigint      NOT NULL DEFAULT 0,
    CONSTRAINT subscription_status_enum CHECK (status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'SUSPENDED', 'CANCELED')),
    CONSTRAINT subscription_app_key     CHECK (app_key ~ '^[a-z][a-z0-9-]{1,39}$'),
    CONSTRAINT subscription_period      CHECK (period_end IS NULL OR period_end > period_start)
);

-- Maximum of ONE active (non-cancelled) subscription per organization + application.
-- It is also the index for the read "current subscription of (org, app)".
CREATE UNIQUE INDEX subscription_one_live_uq ON entitlements.subscription (organization_id, app_key) WHERE status <> 'CANCELED';
-- Impact analysis: who is using this plan version?
CREATE INDEX subscription_plan_version_idx ON entitlements.subscription (plan_version_id);