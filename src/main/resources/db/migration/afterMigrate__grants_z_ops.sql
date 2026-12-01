-- Callback idempotente para V19.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA ops TO management_app;
        GRANT SELECT, INSERT, UPDATE ON ops.scheduler_lock TO management_app;
        REVOKE DELETE, TRUNCATE ON ops.scheduler_lock FROM management_app;
    END IF;
END
$grants$;
