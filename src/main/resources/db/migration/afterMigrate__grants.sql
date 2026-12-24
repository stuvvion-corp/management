-- Flyway callback: executed after EACH migration (idempotent). Minimum privilege for the runtime role.
-- If the role management_app does not exist (local development with a single user) do nothing.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA organizations, catalog, audit, plans, entitlements, metering, billing TO management_app;
        -- Organizations: create/read/change status; never delete
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA organizations TO management_app;
        -- Catalog: read-only (managed by migration)
        GRANT SELECT ON ALL TABLES IN SCHEMA catalog TO management_app;
        -- Audit: insert-only, also by permissions (in addition to the trigger)
        GRANT SELECT, INSERT ON ALL TABLES IN SCHEMA audit TO management_app;
        REVOKE UPDATE, DELETE, TRUNCATE ON ALL TABLES IN SCHEMA audit FROM management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA organizations FROM management_app;
        -- Plans: create/read/update (published versions are also frozen via trigger); never delete
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA plans TO management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA plans FROM management_app;
        -- The entitlement key catalog is managed solely via migration.
        REVOKE INSERT, UPDATE ON plans.entitlement_definition FROM management_app;
        -- The only exception for DELETE: replacing the entitlements of a version in DRAFT status (the trigger prevents this if it is not a draft).
        GRANT DELETE ON plans.plan_version_entitlement TO management_app;
        -- Entitlements: create/read/change status; never delete
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA entitlements TO management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA entitlements FROM management_app;
        -- Subscription history: insert-only also by permissions (in addition to the trigger)
        REVOKE UPDATE ON entitlements.subscription_event FROM management_app;
        -- Metering: read-only metrics catalog; append-only events; aggregation with upsert
        GRANT SELECT ON metering.metric TO management_app;
        GRANT SELECT, INSERT ON metering.usage_event, metering.period_close TO management_app;
        GRANT SELECT, INSERT, UPDATE ON metering.usage_aggregate TO management_app;
        -- Billing: updatable rates/invoices (status), insert-only lines
        GRANT SELECT, INSERT, UPDATE ON billing.rate, billing.invoice, billing.customer_profile, billing.tax_document, billing.auto_renewal TO management_app;
        GRANT SELECT, INSERT ON billing.invoice_line TO management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA metering, billing FROM management_app;
        -- Maintenance of audit partitions (SECURITY DEFINER, see V9)
        GRANT EXECUTE ON FUNCTION audit.ensure_upcoming_partitions(integer) TO management_app;
        END IF;
    -- Read-only role for observability (postgres-exporter / support queries): excludes sensitive business data that could be modified.
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_readonly') THEN
        GRANT USAGE ON SCHEMA organizations, catalog, audit, plans, entitlements, metering, billing TO management_readonly;
        GRANT SELECT ON ALL TABLES IN SCHEMA organizations, catalog, audit, plans, entitlements, metering, billing TO management_readonly;
END IF;
END
$grants$;