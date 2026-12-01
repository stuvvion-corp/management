-- Callback de Flyway (idempotente) para el esquema de cobros (V16). Se ejecuta DESPUÉS de afterMigrate__grants.sql.
DO $grants$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_app') THEN
        GRANT USAGE ON SCHEMA payments TO management_app;
        GRANT SELECT, INSERT, UPDATE ON ALL TABLES IN SCHEMA payments TO management_app;
        REVOKE DELETE, TRUNCATE ON ALL TABLES IN SCHEMA payments FROM management_app;
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'management_readonly') THEN
        GRANT USAGE ON SCHEMA payments TO management_readonly;
        GRANT SELECT ON ALL TABLES IN SCHEMA payments TO management_readonly;
    END IF;
END
$grants$;
