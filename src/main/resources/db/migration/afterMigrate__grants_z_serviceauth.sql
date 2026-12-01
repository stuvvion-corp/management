-- Idempotent callback for V25. Service credentials: no access for the read-only role.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA serviceauth TO management_app;
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA serviceauth TO management_app;
REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA serviceauth FROM management_app;
END IF;
END
$grants$;
