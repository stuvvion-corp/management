-- Failure policy and unit defined by entitlement key (fixed catalog, managed via migration).
-- failure_policy: how an APPLICATION handles a given key when the Management layer is unresponsive AND no last-known-valid state exists.
--   FAIL_OPEN   -> allow (avoid disrupting the client’s business due to our downtime; usage is reconciled later).
--   FAIL_CLOSED -> deny (applies to payment-related or high-risk capabilities: it is better to deny access than to grant excessive access).
-- Initial values ​​= BUSINESS DECISION, pending validation [VERIFY]; changing them requires a new migration.
ALTER TABLE plans.entitlement_definition
    ADD COLUMN unit           text,
    ADD COLUMN failure_policy text NOT NULL DEFAULT 'FAIL_CLOSED';

ALTER TABLE plans.entitlement_definition
    ADD CONSTRAINT entitlement_failure_policy_enum CHECK (failure_policy IN ('FAIL_OPEN', 'FAIL_CLOSED')),
    ADD CONSTRAINT entitlement_unit_len            CHECK (unit IS NULL OR char_length(unit) BETWEEN 1 AND 30);

UPDATE plans.entitlement_definition SET unit = 'count',            failure_policy = 'FAIL_CLOSED' WHERE key = 'cms.content_types.max';
UPDATE plans.entitlement_definition SET unit = 'count',            failure_policy = 'FAIL_OPEN'   WHERE key = 'cms.entries.max';
UPDATE plans.entitlement_definition SET unit = 'count',            failure_policy = 'FAIL_CLOSED' WHERE key = 'cms.locales.max';
UPDATE plans.entitlement_definition SET unit = 'count',            failure_policy = 'FAIL_OPEN'   WHERE key = 'ecommerce.products.max';
UPDATE plans.entitlement_definition SET unit = 'requests/period',  failure_policy = 'FAIL_OPEN'   WHERE key = 'api.requests.monthly';
UPDATE plans.entitlement_definition SET unit = 'GB',               failure_policy = 'FAIL_CLOSED' WHERE key = 'storage.gb';
UPDATE plans.entitlement_definition SET unit = 'flag',             failure_policy = 'FAIL_CLOSED' WHERE key = 'integrations.integration_key.enabled';